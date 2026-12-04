package com.fmyron.exifbox.picker

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PlatformGallerySource
import com.fmyron.exifbox.platform.AndroidExifRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface AndroidReadPermissionHost {
    suspend fun requestReadMediaPermissions(permissions: Array<String>): Boolean
}

class AndroidMediaStoreGallerySource(
    private val context: Context,
    private val permissionHost: AndroidReadPermissionHost,
) : PlatformGallerySource {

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

    override suspend fun loadGalleryPhotos(limit: Int): List<PhotoAssetRef> = withContext(Dispatchers.IO) {
        if (!hasReadPermission()) return@withContext emptyList()

        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
        )
        val sortOrder = "${MediaStore.Images.Media.DATE_TAKEN} DESC, ${MediaStore.Images.Media.DATE_MODIFIED} DESC"

        // 不在此吞异常：查询失败向上抛，由选图页展示明确的错误与重试入口
        val results = mutableListOf<PhotoAssetRef>()
        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            sortOrder,
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
            val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
            val bucketIdx = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)

            while (cursor.moveToNext() && results.size < limit) {
                val id = cursor.getLong(idIdx)
                val fileName = cursor.getString(nameIdx) ?: "photo_$id.jpg"
                val mimeType = cursor.getString(mimeIdx) ?: "image/jpeg"
                val bucketName = if (bucketIdx >= 0) cursor.getString(bucketIdx)?.takeIf { it.isNotBlank() } else null
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)

                results += PhotoAssetRef(
                    id = uri.toString(),
                    uriOrPath = uri.toString(),
                    fileName = fileName,
                    mimeType = mimeType,
                    canModifyOriginal = AndroidExifRepository.isInPlaceWritableFormat(mimeType, fileName),
                    bucketName = bucketName,
                )
            }
        }
        results
    }
}
