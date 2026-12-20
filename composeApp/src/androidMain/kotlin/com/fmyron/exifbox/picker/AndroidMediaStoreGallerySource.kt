package com.fmyron.exifbox.picker

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PlatformGallerySource
import com.fmyron.exifbox.domain.usecase.GalleryFolder
import com.fmyron.exifbox.domain.usecase.ImageFormatCatalog
import com.fmyron.exifbox.domain.usecase.MotionPhotoStripper
import com.fmyron.exifbox.platform.AndroidExifRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

interface AndroidReadPermissionHost {
    suspend fun requestReadMediaPermissions(permissions: Array<String>): Boolean
}

class AndroidMediaStoreGallerySource(
    private val context: Context,
    private val permissionHost: AndroidReadPermissionHost,
) : PlatformGallerySource {

    /** 记录每个相册首页首张 ID；若部分 ROM 忽略 QUERY_ARG_OFFSET 重吐第一页，切回游标切片翻页。 */
    private val firstPageHeadIdByBucket = ConcurrentHashMap<String, String>()
    @Volatile
    private var serverPaginationBroken = false

    /** 动态照片异步探测缓存（按资产 ID）；避免列表反复滚动触发重复文件 I/O。 */
    private val motionPhotoCache = ConcurrentHashMap<String, Boolean>()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val motionProbeDispatcher = Dispatchers.IO.limitedParallelism(4)

    override suspend fun hasReadPermission(): Boolean {
        val hasPrimaryRead = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
        } else {
            context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
        val hasLimitedRead = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            context.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
        } else {
            false
        }
        return hasPrimaryRead || hasLimitedRead
    }

    override suspend fun hasPartialReadPermission(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        val hasFullRead = context.checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) ==
            PackageManager.PERMISSION_GRANTED
        val hasLimitedRead = context.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) ==
            PackageManager.PERMISSION_GRANTED
        return !hasFullRead && hasLimitedRead
    }

    override val canOpenAppSettings: Boolean = true

    override fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (_: Throwable) {
            // 部分 ROM 没有该设置页时静默返回，用户仍可手动进入系统设置
        }
    }

    override suspend fun requestReadPermission(): Boolean {
        val permissions = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.READ_MEDIA_IMAGES)
            } else {
                add(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                add(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(Manifest.permission.ACCESS_MEDIA_LOCATION)
            }
        }.toTypedArray()

        return permissionHost.requestReadMediaPermissions(permissions)
    }

    override suspend fun loadGalleryPhotos(
        limit: Int,
        offset: Int,
        bucketId: String?,
    ): List<PhotoAssetRef> =
        withContext(Dispatchers.IO) {
            if (limit <= 0 || offset < 0) return@withContext emptyList()
            if (!hasReadPermission()) return@withContext emptyList()

            val projection = buildList {
                add(MediaStore.Images.Media._ID)
                add(MediaStore.Images.Media.DISPLAY_NAME)
                add(MediaStore.Images.Media.MIME_TYPE)
                add(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
                add(MediaStore.Images.Media.BUCKET_ID)
                @Suppress("DEPRECATION")
                add(MediaStore.Images.Media.DATA)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(MediaStore.Images.Media.RELATIVE_PATH)
                }
            }.toTypedArray()
            val sortOrder = "${MediaStore.Images.Media.DATE_TAKEN} DESC, " +
                "${MediaStore.Images.Media.DATE_MODIFIED} DESC, " +
                "${MediaStore.Images.Media._ID} DESC"
            val selection = if (bucketId != null) "${MediaStore.Images.Media.BUCKET_ID} = ?" else null
            val selectionArgs = if (bucketId != null) arrayOf(bucketId) else null

            // 注意：不能把 "LIMIT n OFFSET m" 拼进 sortOrder —— 部分 MediaProvider 会直接抛
            // SQLiteException("Invalid token LIMIT")。分页改为在游标上跳过 offset 行、只读 limit 行。
            // 不在此吞异常：查询失败向上抛，由选图页展示明确的错误与重试入口
            val bucketKey = bucketId ?: "__ALL__"
            val initialUseServer = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !serverPaginationBroken
            val results = queryPhotos(
                projection = projection,
                selection = selection,
                selectionArgs = selectionArgs,
                sortOrder = sortOrder,
                offset = offset,
                limit = limit,
                useServerPagination = initialUseServer,
            )
            if (offset == 0) {
                results.firstOrNull()?.id?.let { firstPageHeadIdByBucket[bucketKey] = it }
                return@withContext results
            }
            val headId = firstPageHeadIdByBucket[bucketKey]
            if (initialUseServer && headId != null && results.firstOrNull()?.id == headId) {
                serverPaginationBroken = true
                return@withContext queryPhotos(
                    projection = projection,
                    selection = selection,
                    selectionArgs = selectionArgs,
                    sortOrder = sortOrder,
                    offset = offset,
                    limit = limit,
                    useServerPagination = false,
                )
            }
            results
        }

    override suspend fun detectLiveOrMotionPhoto(asset: PhotoAssetRef): Boolean {
        if (asset.isLiveOrMotionPhoto) return true
        motionPhotoCache[asset.id]?.let { return it }
        if (!ImageFormatCatalog.isJpegFormat(asset.mimeType, asset.fileName)) {
            cacheMotionPhotoResult(asset.id, false)
            return false
        }
        return withContext(motionProbeDispatcher) {
            motionPhotoCache[asset.id]?.let { return@withContext it }
            val detected = probeJpegMotionPhoto(Uri.parse(asset.uriOrPath))
            cacheMotionPhotoResult(asset.id, detected)
            detected
        }
    }

    private fun cacheMotionPhotoResult(assetId: String, isMotion: Boolean) {
        if (motionPhotoCache.size > 4096) {
            motionPhotoCache.clear()
        }
        motionPhotoCache[assetId] = isMotion
    }

    private fun probeJpegMotionPhoto(uri: Uri): Boolean {
        return try {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                val baseOffset = afd.startOffset.coerceAtLeast(0L)
                afd.createInputStream().use { fis ->
                    val channel = fis.channel
                    val fileSize = when {
                        afd.declaredLength > 0L -> afd.declaredLength
                        else -> (channel.size() - baseOffset).coerceAtLeast(0L)
                    }
                    if (fileSize < 4L) return false

                    val readRange: (Long, Int) -> ByteArray = { offset, length ->
                        if (offset < 0L || offset >= fileSize || length <= 0) {
                            ByteArray(0)
                        } else {
                            val toRead = minOf(length.toLong(), fileSize - offset).toInt()
                            val buf = ByteBuffer.allocate(toRead)
                            var pos = baseOffset + offset
                            while (buf.hasRemaining()) {
                                val n = channel.read(buf, pos)
                                if (n <= 0) break
                                pos += n
                            }
                            val count = buf.position()
                            if (count == toRead) buf.array() else buf.array().copyOf(count)
                        }
                    }

                    // 1. 仅按 JPEG 段表定位 XMP APP1（跳过 EXIF/ICC，通常 < 1ms）
                    val xmpSeg = MotionPhotoStripper.findJpegXmpSegment(fileSize, readRange)
                    if (MotionPhotoStripper.hasMotionPhotoXmp(xmpSeg?.xmp)) {
                        return true
                    }
                    // 2. O(1) 读取尾部 2048 字节兼容老款三星 SEFT 动态照片
                    val tailSize = minOf(2048L, fileSize).toInt()
                    val tailBytes = readRange(fileSize - tailSize, tailSize)
                    MotionPhotoStripper.hasSamsungMotionPhotoTail(tailBytes)
                }
            } ?: false
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            false
        }
    }

    override suspend fun loadGalleryFolders(): List<GalleryFolder> = withContext(Dispatchers.IO) {
        if (!hasReadPermission()) return@withContext emptyList()
        val projection = arrayOf(
            MediaStore.Images.Media.BUCKET_ID,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
        )
        // 只查两列并逐行计数，跨进程游标按窗口增量取，不会把全库读进内存
        val folders = LinkedHashMap<String, Pair<String, Int>>()
        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            null,
        )?.use { cursor ->
            val bucketIdIdx = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_ID)
            val bucketNameIdx = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            if (bucketIdIdx < 0) return@withContext emptyList()
            while (cursor.moveToNext()) {
                val bucketId = cursor.getString(bucketIdIdx)?.takeIf { it.isNotBlank() } ?: continue
                val name = if (bucketNameIdx >= 0) {
                    cursor.getString(bucketNameIdx)?.takeIf { it.isNotBlank() }
                } else {
                    null
                } ?: bucketId
                val existing = folders[bucketId]
                folders[bucketId] = if (existing == null) name to 1 else existing.first to existing.second + 1
            }
        }
        folders.map { (id, nameAndCount) ->
            GalleryFolder(id = id, name = nameAndCount.first, count = nameAndCount.second)
        }.sortedBy { it.name }
    }

    private fun queryPhotos(
        projection: Array<String>,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String,
        offset: Int,
        limit: Int,
        useServerPagination: Boolean,
    ): List<PhotoAssetRef> {
        val results = ArrayList<PhotoAssetRef>(limit)
        // API 30+ 让 MediaProvider 在服务端做 LIMIT/OFFSET：翻到第 N 页不必再把前 N 页读出来。
        // 注意 queryArgs 里的 SQL 片段不能带 "LIMIT" 字样（见 LEARNINGS C7）。
        val cursor = if (useServerPagination) {
            val queryArgs = Bundle().apply {
                selection?.let { putString(ContentResolver.QUERY_ARG_SQL_SELECTION, it) }
                selectionArgs?.let { putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, it) }
                putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, sortOrder)
                putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
                putInt(ContentResolver.QUERY_ARG_OFFSET, offset)
            }
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                queryArgs,
                null,
            )
        } else {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder,
            )
        }
        cursor?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
            val bucketNameIdx = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val bucketIdIdx = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_ID)
            @Suppress("DEPRECATION")
            val dataIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATA)
            val relPathIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
            } else {
                -1
            }

            var skipped = 0
            val rowsToSkip = if (useServerPagination) 0 else offset
            while (results.size < limit && cursor.moveToNext()) {
                if (skipped < rowsToSkip) {
                    skipped += 1
                    continue
                }
                val id = cursor.getLong(idIdx)
                val fileName = cursor.getString(nameIdx) ?: "photo_$id.jpg"
                val mimeType = cursor.getString(mimeIdx) ?: "image/jpeg"
                val bucketName = if (bucketNameIdx >= 0) {
                    cursor.getString(bucketNameIdx)?.takeIf { it.isNotBlank() }
                } else {
                    null
                }
                val bucketId = if (bucketIdIdx >= 0) {
                    cursor.getString(bucketIdIdx)?.takeIf { it.isNotBlank() }
                } else {
                    null
                }
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                val rawDataPath = if (dataIdx >= 0) cursor.getString(dataIdx)?.takeIf { it.isNotBlank() } else null
                val relPath = if (relPathIdx >= 0) cursor.getString(relPathIdx)?.takeIf { it.isNotBlank() } else null
                val displayPath = rawDataPath ?: relPath?.let { "${it.trimEnd('/')}/$fileName" }

                results += PhotoAssetRef(
                    id = uri.toString(),
                    uriOrPath = uri.toString(),
                    fileName = fileName,
                    mimeType = mimeType,
                    canModifyOriginal = AndroidExifRepository.isInPlaceWritableFormat(mimeType, fileName),
                    bucketName = bucketName,
                    bucketId = bucketId,
                    displayPath = displayPath,
                )
            }
        }
        return results
    }
}
