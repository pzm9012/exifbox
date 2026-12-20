package com.fmyron.exifbox.platform

import com.fmyron.exifbox.i18n.appStrings
import android.Manifest
import android.app.PendingIntent
import android.app.RecoverableSecurityException
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.PlatformExifRepository
import com.fmyron.exifbox.domain.RawMetadataTag
import com.fmyron.exifbox.domain.RestoreScope
import com.fmyron.exifbox.domain.SaveErrorCodes
import com.fmyron.exifbox.domain.SaveMode
import com.fmyron.exifbox.domain.SaveResult
import com.fmyron.exifbox.domain.StructuredMetadata
import com.fmyron.exifbox.domain.usecase.CameraParamFormat
import com.fmyron.exifbox.domain.usecase.ExifDateTimeUtils
import com.fmyron.exifbox.domain.usecase.ExifTagCatalog
import com.fmyron.exifbox.domain.usecase.XmpCleanCatalog
import com.fmyron.exifbox.domain.usecase.XmpCleaner
import com.fmyron.exifbox.domain.usecase.ImageFormatCatalog
import com.fmyron.exifbox.domain.usecase.MotionPhotoStripResult
import com.fmyron.exifbox.domain.usecase.MotionPhotoStripper
import com.fmyron.exifbox.domain.usecase.RestoreTagSelector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * 由 Android MainActivity 实现，负责拉起 MediaStore.createWriteRequest 或 RecoverableSecurityException 返回的 PendingIntent 并挂起等待授权结果。
 */
interface AndroidWritePermissionHost {
    suspend fun launchIntentSenderForResult(pendingIntent: PendingIntent): Boolean

    /**
     * API 26-28（传统存储）下申请 WRITE_EXTERNAL_STORAGE 运行时权限；
     * API 29 由 RecoverableSecurityException、API 30+ 由 createWriteRequest 覆盖。
     */
    suspend fun requestLegacyWriteStoragePermission(): Boolean
}

class AndroidExifRepository(
    private val context: Context,
    private val permissionHost: AndroidWritePermissionHost,
) : PlatformExifRepository {

    override val supportsInPlaceExifEdit: Boolean = true

    private val contentResolver = context.contentResolver

    override suspend fun readMetadata(
        asset: PhotoAssetRef,
        onCloudDownloadProgress: ((Float) -> Unit)?,
    ): PhotoMetadataBundle = withContext(Dispatchers.IO) {
        val uri = Uri.parse(asset.uriOrPath)
        val readUri = resolveOriginalReadUri(uri)
        val exif = runCatching {
            contentResolver.openInputStream(readUri)?.use { stream -> ExifInterface(stream) }
        }.getOrNull()
            ?: runCatching {
                contentResolver.openInputStream(uri)?.use { stream -> ExifInterface(stream) }
            }.getOrNull()
            ?: error(appStrings().cannotOpenFileStream(asset.uriOrPath))

        val latLong = exif.latLong
        // XMP 是 UTF-8 XML，走字节解码，避免 getAttribute 的 ASCII 解码把中文打成 ??????
        val xmpString = readExifTextAttribute(exif, ExifInterface.TAG_XMP).orEmpty()
        // 三星 SEFT 尾标只存在于 JPEG 动态照片；只对 JPEG 做一次读尾探测，避免 PNG/WebP 等
        // 也额外打开描述符（云端 Provider 还可能因此再拉一轮数据）。
        val isMotionPhoto = MotionPhotoStripper.hasMotionPhotoXmp(xmpString) ||
            (isJpegAsset(asset) && hasSamsungMotionPhotoTailMarker(readUri, uri))

        val mediaInfo = queryMediaStoreInfo(uri)
        val resolvedFileSize = mediaInfo.sizeBytes ?: queryAssetSizeFallback(uri)

        val focalLengthFormatted = CameraParamFormat.focalLength(exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0))
            ?: exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)

        val flashSummary = CameraParamFormat.flash(exif.getAttributeInt(ExifInterface.TAG_FLASH, -1))

        val exposureBiasFormatted = exif.getAttribute(ExifInterface.TAG_EXPOSURE_BIAS_VALUE)
            ?.toDoubleOrNull()
            ?.let(CameraParamFormat::exposureBias)

        val whiteBalanceSummary = exif.getAttributeInt(ExifInterface.TAG_WHITE_BALANCE, -1)
            .let(CameraParamFormat::whiteBalance)

        val structured = StructuredMetadata(
            dateTimeOriginal = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL),
            createDate = exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED),
            modifyDate = exif.getAttribute(ExifInterface.TAG_DATETIME),
            offsetTimeOriginal = exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL),
            assetCreationEpochMs = mediaInfo.dateTakenMs,
            fileModifiedEpochMs = mediaInfo.dateModifiedMs,
            latitudeWgs84 = latLong?.getOrNull(0),
            longitudeWgs84 = latLong?.getOrNull(1),
            make = readExifTextAttribute(exif, ExifInterface.TAG_MAKE),
            model = readExifTextAttribute(exif, ExifInterface.TAG_MODEL),
            lensModel = readExifTextAttribute(exif, ExifInterface.TAG_LENS_MODEL),
            focalLength = focalLengthFormatted,
            exposureTime = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME),
            fNumber = exif.getAttribute(ExifInterface.TAG_F_NUMBER),
            iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.toIntOrNull(),
            exposureBias = exposureBiasFormatted,
            whiteBalance = whiteBalanceSummary,
            flash = flashSummary,
            width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0).takeIf { it > 0 },
            height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0).takeIf { it > 0 },
            fileSizeBytes = resolvedFileSize,
            orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_UNDEFINED,
            ).takeIf { it != ExifInterface.ORIENTATION_UNDEFINED },
            artist = readExifTextAttribute(exif, ExifInterface.TAG_ARTIST)?.takeIf { it.isNotBlank() },
            software = readExifTextAttribute(exif, ExifInterface.TAG_SOFTWARE)?.takeIf { it.isNotBlank() },
        )

        val inPlaceWritable = isInPlaceWritableFormat(asset.mimeType, asset.fileName)
        // Android 10+ 未授予 ACCESS_MEDIA_LOCATION 时，MediaStore 打开的流会被剥掉 GPS：
        // 此时「没有定位」只是读不到，撤销要按「读不到」处理而不是当成「原本没有」。
        val mediaStoreBacked = isMediaStoreUri(uri) || resolveDocumentMediaStoreUri(context, uri) != null
        val locationReadable = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            !mediaStoreBacked ||
            context.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED
        val rawTags = extractRawTags(
            exif = exif,
            asset = asset,
            structured = structured,
            xmpString = xmpString,
            isMotionPhoto = isMotionPhoto,
            canWrite = inPlaceWritable,
        )

        PhotoMetadataBundle(
            asset = asset.copy(
                fileName = mediaInfo.displayName ?: queryOpenableDisplayName(uri) ?: asset.fileName,
                isLiveOrMotionPhoto = isMotionPhoto,
                canModifyOriginal = asset.canModifyOriginal && canAttemptInPlaceWrite(context, uri) && inPlaceWritable,
            ),
            structured = structured,
            rawTags = rawTags,
            locationReadable = locationReadable,
            nonRestorableTags = extractNonRestorableTags(exif),
        )
    }

    override suspend fun requestWritePermission(assets: List<PhotoAssetRef>, mode: SaveMode): Boolean {
        if (mode == SaveMode.SAVE_AS_NEW) {
            // 另存新图：API 29+ 走 scoped storage 向 MediaStore 插入免权限；
            // API 26-28（Android 8/9）仍需要 WRITE_EXTERNAL_STORAGE，否则首次另存直接失败。
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ||
                permissionHost.requestLegacyWriteStoragePermission()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canManageMedia(context)) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            // URI 探测（openFileDescriptor / 逐 URI query）必须离开主线程：
            // 批量 100 张时是上百次串行 Binder IPC，云盘 provider 会直接把 UI 卡住。
            val probe = withContext(Dispatchers.IO) {
                val parsedUris = assets.map { Uri.parse(it.uriOrPath) }
                val writableMediaUris = parsedUris
                    .mapNotNull { resolveDocumentMediaStoreUri(context, it) }
                    .distinct()
                if (writableMediaUris.isNotEmpty()) {
                    // 已经能写（本应用自己入库、相册已授权、或系统已记住授权）就别再弹一次授权框：
                    // 先用可写文件描述符探测，只有确实写不了的才去 createWriteRequest。
                    val needPrompt = writableMediaUris.filterNot { canOpenWritableDescriptor(context, it) }
                    if (needPrompt.isEmpty()) {
                        WriteAccessProbe.Granted
                    } else {
                        WriteAccessProbe.Prompt(MediaStore.createWriteRequest(contentResolver, needPrompt))
                    }
                } else if (parsedUris.isNotEmpty() && parsedUris.all { safDocumentSupportsWrite(context, it) }) {
                    // SAF 文档必须真的带 FLAG_SUPPORTS_WRITE 才算可写，否则只读文档会误显示「可修改原图」
                    WriteAccessProbe.Granted
                } else {
                    WriteAccessProbe.Denied
                }
            }
            return when (probe) {
                WriteAccessProbe.Granted -> true
                WriteAccessProbe.Denied -> false
                // 拉起系统授权框必须在主线程
                is WriteAccessProbe.Prompt -> permissionHost.launchIntentSenderForResult(probe.intent)
            }
        }
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) return true
        // API 26-28（传统存储）：改写他人应用的照片需要 WRITE_EXTERNAL_STORAGE 运行时授权
        return permissionHost.requestLegacyWriteStoragePermission()
    }

    /** [requestWritePermission] 的探测结果：可写 / 需要系统授权框 / 明确不可写。 */
    private sealed interface WriteAccessProbe {
        data object Granted : WriteAccessProbe
        data object Denied : WriteAccessProbe
        data class Prompt(val intent: PendingIntent) : WriteAccessProbe
    }

    override suspend fun applyMetadataPatch(
        asset: PhotoAssetRef,
        patch: MetadataPatch,
        mode: SaveMode,
    ): SaveResult = withContext(Dispatchers.IO) {
        try {
            val sourceUri = Uri.parse(asset.uriOrPath)
            if (ImageFormatCatalog.isRawFormat(asset.mimeType, asset.fileName)) {
                return@withContext SaveResult(
                    assetId = asset.id,
                    success = false,
                    errorCode = SaveErrorCodes.RAW_READ_ONLY,
                    errorMessage = appStrings().rawReadOnlyError(asset.fileName),
                )
            }

            when (mode) {
                SaveMode.MODIFY_ORIGINAL -> {
                    if (!ImageFormatCatalog.isInPlaceWritableFormat(asset.mimeType, asset.fileName)) {
                        return@withContext SaveResult(
                            assetId = asset.id,
                            success = false,
                            errorCode = SaveErrorCodes.UNSUPPORTED_INPLACE_FORMAT,
                            errorMessage = appStrings().formatInPlaceUnsupportedError(asset.mimeType),
                        )
                    }
                    modifyOriginalInPlace(asset, sourceUri, patch)
                }

                SaveMode.SAVE_AS_NEW -> {
                    if (ImageFormatCatalog.isHeicFormat(asset.mimeType, asset.fileName)) {
                        return@withContext SaveResult(
                            assetId = asset.id,
                            success = false,
                            errorCode = SaveErrorCodes.ANDROID_HEIC_WRITE_UNSUPPORTED,
                            errorMessage = appStrings().androidHeicUnsupportedError,
                        )
                    }
                    // isInPlaceWritableFormat 已排除 RAW 与 HEIC，无需再单独判断
                    if (!ImageFormatCatalog.isInPlaceWritableFormat(asset.mimeType, asset.fileName)) {
                        return@withContext SaveResult(
                            assetId = asset.id,
                            success = false,
                            errorCode = SaveErrorCodes.UNSUPPORTED_FORMAT,
                            errorMessage = appStrings().formatWriteUnsupportedError(asset.mimeType),
                        )
                    }
                    saveAsNewCopy(asset, sourceUri, patch)
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (throwable: Throwable) {
            val msg = when {
                ImageFormatCatalog.isHeicFormat(asset.mimeType, asset.fileName) ->
                    appStrings().androidHeicIoError(throwable.message)
                throwable is SecurityException ->
                    appStrings().writePermissionNotGrantedError
                else ->
                    throwable.message?.takeIf { it.isNotBlank() } ?: appStrings().writeFailedDefault
            }
            SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = if (throwable is SecurityException) {
                    SaveErrorCodes.PERMISSION_DENIED
                } else {
                    SaveErrorCodes.ANDROID_WRITE_ERROR
                },
                errorMessage = msg,
            )
        }
    }

    override suspend fun exportStaticPhoto(asset: PhotoAssetRef): SaveResult = withContext(Dispatchers.IO) {
        if (ImageFormatCatalog.isRawFormat(asset.mimeType, asset.fileName)) {
            return@withContext SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = SaveErrorCodes.RAW_READ_ONLY,
                errorMessage = appStrings().rawReadOnlyError(asset.fileName),
            )
        }
        if (ImageFormatCatalog.isHeicFormat(asset.mimeType, asset.fileName)) {
            return@withContext SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = SaveErrorCodes.MOTION_PHOTO_EXPORT_UNSUPPORTED,
                errorMessage = appStrings().exportStaticHeicUnsupportedError,
            )
        }

        val sourceUri = Uri.parse(asset.uriOrPath)
        val sourceTemp = File.createTempFile("motion_src_", ".tmp", context.cacheDir)
        var insertedUri: Uri? = null
        try {
            val readUri = resolveOriginalReadUri(sourceUri)
            (runCatching { contentResolver.openInputStream(readUri) }.getOrNull()
                ?: contentResolver.openInputStream(sourceUri))
                ?.use { input ->
                    sourceTemp.outputStream().use { output -> input.copyTo(output) }
                } ?: error(appStrings().cannotReadOriginalBytesError)

            // 按区间随机读取定位标准 XMP APP1 段并校验 MP4 头，避免高像素动态照片整份读入 JVM 堆引发 OOM
            var xmpSegment: com.fmyron.exifbox.domain.usecase.JpegXmpSegment? = null
            var sourceXmp: String? = null
            val inspected = RandomAccessFile(sourceTemp, "r").use { raf ->
                val fileSize = raf.length()
                val readRange: (Long, Int) -> ByteArray = { offset, length ->
                    if (offset < 0L || offset >= fileSize || length <= 0) {
                        ByteArray(0)
                    } else {
                        val toRead = minOf(length.toLong(), fileSize - offset).toInt()
                        val buf = ByteArray(toRead)
                        raf.seek(offset)
                        var readTotal = 0
                        while (readTotal < toRead) {
                            val n = raf.read(buf, readTotal, toRead - readTotal)
                            if (n <= 0) break
                            readTotal += n
                        }
                        if (readTotal == toRead) buf else buf.copyOf(readTotal)
                    }
                }
                xmpSegment = MotionPhotoStripper.findJpegXmpSegment(fileSize, readRange)
                sourceXmp = xmpSegment?.xmp ?: runCatching {
                    readExifTextAttribute(ExifInterface(sourceTemp), ExifInterface.TAG_XMP)
                }.getOrNull()
                MotionPhotoStripper.inspectJpeg(
                    fileSize = fileSize,
                    xmp = sourceXmp,
                    readRange = readRange,
                )
            }

            val staticJpegLength = when (inspected) {
                MotionPhotoStripResult.NotMotionPhoto -> {
                    return@withContext SaveResult(
                        assetId = asset.id,
                        success = false,
                        errorCode = SaveErrorCodes.NOT_MOTION_PHOTO,
                        errorMessage = appStrings().exportStaticNotMotionPhotoError,
                    )
                }

                MotionPhotoStripResult.NotJpeg,
                MotionPhotoStripResult.InvalidPayload,
                -> {
                    return@withContext SaveResult(
                        assetId = asset.id,
                        success = false,
                        errorCode = SaveErrorCodes.MOTION_PHOTO_EXPORT_UNSUPPORTED,
                        errorMessage = appStrings().exportStaticUnsupportedFormatError,
                    )
                }

                is MotionPhotoStripResult.Stripped -> inspected.staticJpegLength
            }

            val sourceInfo = queryMediaStoreInfo(sourceUri)
            val newDisplayName = MotionPhotoStripper.buildStaticFileName(asset.fileName)
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, newDisplayName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                if (sourceInfo.dateTakenMs != null) {
                    put(MediaStore.Images.Media.DATE_TAKEN, sourceInfo.dateTakenMs)
                    put(MediaStore.Images.Media.DATE_MODIFIED, sourceInfo.dateTakenMs / 1000L)
                } else if (sourceInfo.dateModifiedMs != null) {
                    put(MediaStore.Images.Media.DATE_MODIFIED, sourceInfo.dateModifiedMs / 1000L)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }

            val createdUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error(appStrings().mediaStoreInsertFailedError)
            insertedUri = createdUri

            // 单次流式写出静态 JPEG：直接段级原地替换 XMP APP1（保持等长零位移），
            // 全程不调用 ExifInterface.saveAttributes()，避免重写 EXIF APP1 丢弃厂商私有标签
            // （如小米 0x9999 XiaomiSettings 徕卡经典/生动信息、0x9a00 XiaomiModel、MakerNote 等）。
            val cleanedXmp = sourceXmp?.takeIf { it.isNotBlank() }
                ?.let { xmp -> MotionPhotoStripper.cleanMotionPhotoXmp(xmp) }
            var xmpWarning: String? = null
            val activeXmpSeg = xmpSegment
            val patchedXmpSegment: ByteArray? = if (
                activeXmpSeg != null &&
                cleanedXmp != null &&
                cleanedXmp.xmp != activeXmpSeg.xmp
            ) {
                MotionPhotoStripper.buildPatchedXmpApp1Segment(
                    cleanedXmp = cleanedXmp.xmp,
                    targetXmpByteLength = activeXmpSeg.xmpByteLength,
                ).also { built ->
                    if (built == null) xmpWarning = appStrings().exportStaticXmpWarning
                }
            } else {
                if (cleanedXmp != null && cleanedXmp.xmp != sourceXmp && activeXmpSeg == null) {
                    xmpWarning = appStrings().exportStaticXmpWarning
                }
                null
            }
            if (cleanedXmp != null && cleanedXmp.unresolved.isNotEmpty()) {
                xmpWarning = appStrings().exportStaticXmpWarning
            }

            val canPatchXmpSegment = activeXmpSeg != null &&
                patchedXmpSegment != null &&
                patchedXmpSegment.size == activeXmpSeg.segmentTotalLength &&
                activeXmpSeg.segmentStart + activeXmpSeg.segmentTotalLength <= staticJpegLength
            if (patchedXmpSegment != null && !canPatchXmpSegment) {
                // 补丁不等长或 XMP 段超出静态图范围时只能原样复制，动态标记会留下，必须给出警告
                xmpWarning = appStrings().exportStaticXmpWarning
            }

            contentResolver.openOutputStream(createdUri)?.use { out ->
                if (canPatchXmpSegment) {
                    writeStaticJpegWithPatchedXmp(
                        source = sourceTemp,
                        output = out,
                        staticJpegLength = staticJpegLength,
                        xmpSegmentStart = activeXmpSeg.segmentStart,
                        xmpSegmentTotalLength = activeXmpSeg.segmentTotalLength,
                        patchedXmpSegment = patchedXmpSegment,
                    )
                } else {
                    copyFileRange(sourceTemp, startOffset = 0L, byteCount = staticJpegLength, output = out)
                }
            } ?: error(appStrings().cannotWriteNewPhotoStreamError)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val publishValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                contentResolver.update(createdUri, publishValues, null, null)
            }

            SaveResult(
                assetId = asset.id,
                success = true,
                newAssetId = createdUri.toString(),
                warningMessage = xmpWarning,
            )
        } catch (ce: CancellationException) {
            insertedUri?.let { uri ->
                try {
                    contentResolver.delete(uri, null, null)
                } catch (_: Throwable) {
                }
            }
            throw ce
        } catch (throwable: Throwable) {
            insertedUri?.let { uri ->
                try {
                    contentResolver.delete(uri, null, null)
                } catch (_: Throwable) {
                }
            }
            SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = if (throwable is SecurityException) {
                    SaveErrorCodes.PERMISSION_DENIED
                } else {
                    SaveErrorCodes.ANDROID_WRITE_ERROR
                },
                errorMessage = if (throwable is SecurityException) {
                    appStrings().writePermissionNotGrantedError
                } else {
                    throwable.message?.takeIf { it.isNotBlank() } ?: appStrings().writeFailedDefault
                },
            )
        } finally {
            sourceTemp.delete()
        }
    }

    /** 分块把文件前 [byteCount] 字节写入 [output]，避免整文件读入内存。 */
    private fun writeStaticJpegWithPatchedXmp(
        source: File,
        output: OutputStream,
        staticJpegLength: Long,
        xmpSegmentStart: Long,
        xmpSegmentTotalLength: Int,
        patchedXmpSegment: ByteArray,
    ) {
        RandomAccessFile(source, "r").use { raf ->
            copyRafRange(raf, startOffset = 0L, byteCount = xmpSegmentStart, output = output)
            output.write(patchedXmpSegment)
            val tailStart = xmpSegmentStart + xmpSegmentTotalLength
            val tailLength = staticJpegLength - tailStart
            if (tailLength > 0L) {
                copyRafRange(raf, startOffset = tailStart, byteCount = tailLength, output = output)
            }
        }
    }

    private fun copyFileRange(source: File, startOffset: Long, byteCount: Long, output: OutputStream) {
        RandomAccessFile(source, "r").use { raf ->
            copyRafRange(raf, startOffset = startOffset, byteCount = byteCount, output = output)
        }
    }

    private fun copyRafRange(raf: RandomAccessFile, startOffset: Long, byteCount: Long, output: OutputStream) {
        if (byteCount <= 0L) return
        raf.seek(startOffset)
        val buffer = ByteArray(8 * 1024)
        var remaining = byteCount
        while (remaining > 0L) {
            val toRead = minOf(buffer.size.toLong(), remaining).toInt()
            val n = raf.read(buffer, 0, toRead)
            if (n <= 0) break
            output.write(buffer, 0, n)
            remaining -= n
        }
        if (remaining > 0L) {
            error(appStrings().cannotReadOriginalBytesError)
        }
    }

    private fun isJpegAsset(asset: PhotoAssetRef): Boolean =
        ImageFormatCatalog.isJpegFormat(asset.mimeType, asset.fileName)

    /** 读取文件尾部最多 2048 字节探测三星 `MotionPhoto_Data` SEFT 标记，避免把整张图读入内存。 */
    private fun hasSamsungMotionPhotoTailMarker(primaryUri: Uri, fallbackUri: Uri): Boolean {
        val uris = if (primaryUri == fallbackUri) listOf(primaryUri) else listOf(primaryUri, fallbackUri)
        for (uri in uris) {
            val matched = runCatching {
                contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    val len = afd.length
                    if (len <= 0L) return@use false
                    val tailSize = minOf(len, 2048L).toInt()
                    afd.createInputStream().use { fis ->
                        fis.channel.position(afd.startOffset + len - tailSize)
                        val buffer = ByteArray(tailSize)
                        var readTotal = 0
                        while (readTotal < tailSize) {
                            val n = fis.read(buffer, readTotal, tailSize - readTotal)
                            if (n <= 0) break
                            readTotal += n
                        }
                        MotionPhotoStripper.hasSamsungMotionPhotoTail(
                            if (readTotal == tailSize) buffer else buffer.copyOf(readTotal),
                        )
                    }
                } ?: false
            }.getOrDefault(false)
            if (matched) return true
        }
        return false
    }

    private data class RestoredTimestamps(
        val dateTakenMs: Long?,
        val dateModifiedMs: Long?,
    )

    override suspend fun restoreSnapshot(
        asset: PhotoAssetRef,
        beforeBundle: PhotoMetadataBundle,
        restoreScopes: Set<RestoreScope>?,
        touchedRawTags: Set<String>?,
    ): SaveResult = withContext(Dispatchers.IO) {
        val scopes = restoreScopes ?: RestoreScope.entries.toSet()
        if (scopes.isEmpty()) {
            // 只重命名等未动元数据的批次：无需回写，避免空写一遍文件
            return@withContext SaveResult(assetId = asset.id, success = true)
        }
        val restoreTime = RestoreScope.TIME in scopes
        val restoreLocation = RestoreScope.LOCATION in scopes
        val restoreTags = RestoreScope.TAGS in scopes

        val originalWritableMap = beforeBundle.rawTags
            .filter { it.isWritable }
            .associate { it.key to it.rawValue }

        // 只回写「这条补丁真正写过的标签」；只有全量隐私清理（touchedRawTags 为 null）才
        // 退回按 restoreScopes 分组过滤。raw tag 编辑/删除的时间、GPS 标签 scope 只记为 TAGS，
        // 再叠一层分组过滤会让撤销静默失效（见 RestoreTagSelector）。
        val restorableTagValues = RestoreTagSelector.select(
            originalWritable = originalWritableMap,
            restoreScopes = scopes,
            touchedRawTags = touchedRawTags,
        )

        // 只删除「本次补丁可能新增」的标签：有精确 touchedRawTags 时直接以它为准，
        // 避免克隆新增 DateTimeDigitized / DateTime 后因缺少 TIME scope 而残留。
        val tagsToRemove = RestoreTagSelector.selectRemovals(
            inspectedTags = INSPECTED_TAGS.map { it.second },
            existingWritableKeys = originalWritableMap.keys,
            protectedTags = PROTECTED_TAGS,
            nonRoundtripTags = NON_ROUNDTRIP_TAGS,
            restoreScopes = scopes,
            touchedRawTags = touchedRawTags,
            locationReadable = beforeBundle.locationReadable,
        )

        val knownLat = beforeBundle.structured.latitudeWgs84
        val knownLon = beforeBundle.structured.longitudeWgs84
        // 仅改坐标（touchedRawTags 仅含经纬度 4 项）时不能打开 clearLocation，
        // 否则会调用 clearGpsTags 连同后续批次新增的海拔/方向等一并抹掉
        val clearWholeGpsGroup = restoreLocation &&
            knownLat == null &&
            beforeBundle.locationReadable &&
            (touchedRawTags == null || touchedRawTags.containsAll(ExifTagCatalog.GPS_TAG_NAMES))

        val restorePatch = MetadataPatch(
            newDateTimeOriginal = if (restoreTime) beforeBundle.structured.dateTimeOriginal else null,
            syncAllTimeFields = false,
            clearLocation = clearWholeGpsGroup,
            newLatitudeWgs84 = if (restoreLocation) knownLat else null,
            newLongitudeWgs84 = if (restoreLocation) knownLon else null,
            rawTagOverrides = restorableTagValues,
            rawTagRemovals = tagsToRemove,
        )
        val sourceUri = Uri.parse(asset.uriOrPath)
        val shouldRestoreTimestamps = restoreTime ||
            (touchedRawTags != null && ExifInterface.TAG_DATETIME_ORIGINAL in touchedRawTags)
        val restoredTimestamps = if (shouldRestoreTimestamps) {
            RestoredTimestamps(
                dateTakenMs = beforeBundle.structured.assetCreationEpochMs,
                dateModifiedMs = beforeBundle.structured.fileModifiedEpochMs,
            )
        } else {
            null
        }
        val result = if (ImageFormatCatalog.isRawFormat(asset.mimeType, asset.fileName)) {
            SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = SaveErrorCodes.RAW_READ_ONLY,
                errorMessage = appStrings().rawReadOnlyError(asset.fileName),
            )
        } else if (!ImageFormatCatalog.isInPlaceWritableFormat(asset.mimeType, asset.fileName)) {
            SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = SaveErrorCodes.UNSUPPORTED_INPLACE_FORMAT,
                errorMessage = appStrings().formatInPlaceUnsupportedError(asset.mimeType),
            )
        } else {
            try {
                modifyOriginalInPlace(asset, sourceUri, restorePatch, restoredTimestamps)
            } catch (ce: CancellationException) {
                throw ce
            } catch (throwable: Throwable) {
                SaveResult(
                    assetId = asset.id,
                    success = false,
                    errorCode = if (throwable is SecurityException) {
                        SaveErrorCodes.PERMISSION_DENIED
                    } else {
                        SaveErrorCodes.ANDROID_WRITE_ERROR
                    },
                    errorMessage = if (throwable is SecurityException) {
                        // 与 applyMetadataPatch 对齐：权限失败给本地化文案，不透传系统英文原文
                        appStrings().writePermissionNotGrantedError
                    } else {
                        throwable.message?.takeIf { it.isNotBlank() } ?: appStrings().writeFailedDefault
                    },
                )
            }
        }

        val lostNonRestorableTags = beforeBundle.nonRestorableTags.filter { tag ->
            if (touchedRawTags != null) {
                tag in touchedRawTags
            } else {
                when {
                    tag in GPS_TAGS -> restoreLocation
                    tag in TIME_TAGS -> restoreTime
                    else -> restoreTags
                }
            }
        }
        val locationUnavailable = restoreLocation && !beforeBundle.locationReadable
        if (result.success && (locationUnavailable || lostNonRestorableTags.isNotEmpty())) {
            val extraWarnings = buildList {
                if (locationUnavailable) add(appStrings().restoreLocationUnavailableWarning)
                if (lostNonRestorableTags.isNotEmpty()) {
                    add(appStrings().restoreNonRestorableTagsWarning(lostNonRestorableTags))
                }
            }
            val mergedWarning = (listOfNotNull(result.warningMessage) + extraWarnings)
                .distinct()
                .joinToString(" ")
                .ifBlank { null }
            result.copy(
                warningMessage = mergedWarning,
                partialRestore = true,
            )
        } else {
            result
        }
    }

    private suspend fun modifyOriginalInPlace(
        asset: PhotoAssetRef,
        uri: Uri,
        patch: MetadataPatch,
        restoredTimestamps: RestoredTimestamps? = null,
    ): SaveResult {
        val targetUri = resolveDocumentMediaStoreUri(context, uri) ?: uri
        val canWriteTarget = isWritableMediaStoreUri(targetUri) || safDocumentSupportsWrite(context, targetUri)
        if (!canWriteTarget) {
            return SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = SaveErrorCodes.READ_ONLY_URI,
                errorMessage = appStrings().readOnlyUriError,
            )
        }
        if (asset.isLiveOrMotionPhoto && patch.clearsAllMetadata()) {
            return SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = SaveErrorCodes.MOTION_PHOTO_PROTECTED,
                errorMessage = appStrings().motionPhotoInPlaceAllClearError,
            )
        }

        var writeWarning: String? = null
        var timestampWarning: String? = null
        if (patch.hasMetadataEdits()) {
            try {
                writeWarning = writeAttributesToUri(targetUri, patch)
            } catch (securityEx: SecurityException) {
                when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && isWritableMediaStoreUri(targetUri) -> {
                        val pendingIntent = MediaStore.createWriteRequest(contentResolver, listOf(targetUri))
                        val granted = permissionHost.launchIntentSenderForResult(pendingIntent)
                        if (!granted) {
                            return SaveResult(
                                assetId = asset.id,
                                success = false,
                                errorCode = SaveErrorCodes.PERMISSION_DENIED,
                                errorMessage = appStrings().writePermissionNotGrantedError,
                            )
                        }
                        writeWarning = writeAttributesToUri(targetUri, patch)
                    }
                    Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && securityEx is RecoverableSecurityException -> {
                        val granted = permissionHost.launchIntentSenderForResult(securityEx.userAction.actionIntent)
                        if (!granted) {
                            return SaveResult(
                                assetId = asset.id,
                                success = false,
                                errorCode = SaveErrorCodes.PERMISSION_DENIED,
                                errorMessage = appStrings().writePermissionNotGrantedError,
                            )
                        }
                        writeWarning = writeAttributesToUri(targetUri, patch)
                    }
                    else -> throw securityEx
                }
            }

            // EXIF 本体已写成功；MediaStore 拍摄时间 / 文件 mtime 同步失败不能静默（铁律 6）
            if (isWritableMediaStoreUri(targetUri)) {
                timestampWarning = if (restoredTimestamps != null) {
                    restoreMediaStoreTimestamps(targetUri, restoredTimestamps)
                } else {
                    syncMediaStoreTimestamps(targetUri, patch, readOffsetTimeOriginal(targetUri))
                }
            }
        } else if (restoredTimestamps != null && isWritableMediaStoreUri(targetUri)) {
            // 原图没有 EXIF 时间且无需改写其他标签时，仍需恢复 MediaStore DATE_TAKEN 与文件 mtime
            timestampWarning = restoreMediaStoreTimestamps(targetUri, restoredTimestamps)
        }

        val renameOutcome = if (patch.renameToShootingTime) {
            renameMediaToShootingTime(asset, targetUri, patch)
        } else {
            RenameOutcome()
        }
        val combinedWarning = listOfNotNull(writeWarning, timestampWarning, renameOutcome.warning)
            .joinToString(" ")
            .ifBlank { null }
        return SaveResult(
            assetId = asset.id,
            success = true,
            newAssetId = renameOutcome.newUri?.takeIf { it.toString() != asset.uriOrPath }?.toString(),
            warningMessage = combinedWarning,
        )
    }

    /** 写 EXIF 属性；返回可解释的降级警告（如非 ASCII 文本回退），无警告为 null（铁律 6）。 */
    private fun writeAttributesToUri(uri: Uri, patch: MetadataPatch): String? {
        contentResolver.openFileDescriptor(uri, "rw")?.use { pfd ->
            val exif = ExifInterface(pfd.fileDescriptor)
            val warning = applyPatchToExif(exif, patch)
            exif.saveAttributes()
            return warning
        } ?: error(appStrings().cannotOpenWriteDescriptorError)
    }

    /** 读取照片自带的时区标签，仅用于时间戳换算，不参与写入。 */
    private fun readOffsetTimeOriginal(uri: Uri): String? = runCatching {
        contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL)
        }
    }.getOrNull()

    private fun saveAsNewCopy(
        asset: PhotoAssetRef,
        sourceUri: Uri,
        patch: MetadataPatch,
    ): SaveResult {
        val tempFile = File.createTempFile("exif_copy_", ".tmp", context.cacheDir)
        var insertedUri: Uri? = null
        try {
            val readUri = resolveOriginalReadUri(sourceUri)
            // 1. 按原始字节流无损拷贝，绝不解码为 Bitmap 重压缩
            (runCatching { contentResolver.openInputStream(readUri) }.getOrNull()
                ?: contentResolver.openInputStream(sourceUri))
                ?.use { input ->
                    tempFile.outputStream().use { output -> input.copyTo(output) }
                } ?: error(appStrings().cannotReadOriginalBytesError)

            // 2. 在临时文件上修改元数据；降级警告随结果带回（铁律 6）
            val exif = ExifInterface(tempFile)
            val writeWarning = applyPatchToExif(exif, patch)
            exif.saveAttributes()

            // 3. 通过 MediaStore IS_PENDING 原子写入新图
            val sourceInfo = queryMediaStoreInfo(sourceUri)
            val isTimeCleared = patch.clearsTimeMetadata() && patch.newDateTimeOriginal == null
            val existingOffset = exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL)
            val epochMs = when {
                patch.newDateTimeOriginal != null ->
                    parseExifDateToEpochMs(patch.newDateTimeOriginal, existingOffset)
                isTimeCleared -> null
                else -> sourceInfo.dateTakenMs
            }

            val newDisplayName = if (patch.renameToShootingTime) {
                val effectiveExifTime = ExifDateTimeUtils.pickCaptureTime(
                    explicit = patch.newDateTimeOriginal,
                    dateTimeOriginal = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL),
                    digitized = exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED),
                    modify = exif.getAttribute(ExifInterface.TAG_DATETIME),
                )
                ExifDateTimeUtils.buildShootingTimeFileName(effectiveExifTime, asset.fileName)
                    ?: buildNewFileName(asset.fileName)
            } else {
                buildNewFileName(asset.fileName)
            }
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, newDisplayName)
                put(MediaStore.Images.Media.MIME_TYPE, asset.mimeType)
                if (epochMs != null) {
                    put(MediaStore.Images.Media.DATE_TAKEN, epochMs)
                    put(MediaStore.Images.Media.DATE_MODIFIED, epochMs / 1000L)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }

            val createdUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error(appStrings().mediaStoreInsertFailedError)
            insertedUri = createdUri

            contentResolver.openOutputStream(createdUri)?.use { out ->
                tempFile.inputStream().use { input -> input.copyTo(out) }
            } ?: error(appStrings().cannotWriteNewPhotoStreamError)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val publishValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                contentResolver.update(createdUri, publishValues, null, null)
            }

            return SaveResult(
                assetId = asset.id,
                success = true,
                newAssetId = createdUri.toString(),
                warningMessage = writeWarning,
            )
        } catch (t: Throwable) {
            insertedUri?.let { uri ->
                try {
                    contentResolver.delete(uri, null, null)
                } catch (_: Throwable) {
                }
            }
            throw t
        } finally {
            tempFile.delete()
        }
    }

    /**
     * 把补丁应用到 EXIF；返回可解释的降级警告（铁律 6）。
     * 目前唯一的降级：UTF-8 反射写入不可用时，非 ASCII 文本（如中文）会被 androidx
     * ExifInterface 按 ASCII 编码写成 `?` —— 必须告知用户，不能静默。
     */
    private fun applyPatchToExif(exif: ExifInterface, patch: MetadataPatch): String? {
        // 保护红线：提前备份方向与色彩空间标签，防止隐私全清理导致照片倒转或发灰
        val savedOrientation = exif.getAttribute(ExifInterface.TAG_ORIENTATION)
        val savedColorSpace = exif.getAttribute(ExifInterface.TAG_COLOR_SPACE)

        var nonAsciiDowngraded = false
        var xmpWarning: String? = null

        if (patch.clearsAllMetadata()) {
            ALL_CLEANABLE_TAGS.forEach { tag -> exif.setAttribute(tag, null) }
        } else {
            if (patch.clearsLocationMetadata()) clearGpsTags(exif)
            if (patch.clearsTimeMetadata()) clearTimeTags(exif)
            if (patch.clearsDeviceMetadata()) clearDeviceTags(exif)
            // EXIF/TIFF 清掉不等于干净：同一份 GPS/设备/时间常还有 XMP 副本，
            // 只删 IFD 会让「已清理定位」在其它看图软件里继续可见（全清时整块 XMP 已删，无需再处理）
            xmpWarning = cleanXmpForScopes(exif, patch)
        }

        patch.newDateTimeOriginal?.let { exifDate ->
            exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, exifDate)
            if (patch.syncAllTimeFields) {
                exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, exifDate)
                exif.setAttribute(ExifInterface.TAG_DATETIME, exifDate)
            }
        }

        if (patch.clearLocation) {
            clearGpsTags(exif)
        } else if (patch.newLatitudeWgs84 != null && patch.newLongitudeWgs84 != null) {
            exif.setLatLong(patch.newLatitudeWgs84, patch.newLongitudeWgs84)
        }

        if (patch.clearArtist) {
            exif.setAttribute(ExifInterface.TAG_ARTIST, null)
        } else if (patch.newArtist != null) {
            if (!setUtf8Attribute(exif, ExifInterface.TAG_ARTIST, patch.newArtist)) nonAsciiDowngraded = true
        }

        if (patch.clearSoftware) {
            exif.setAttribute(ExifInterface.TAG_SOFTWARE, null)
        } else if (patch.newSoftware != null) {
            if (!setUtf8Attribute(exif, ExifInterface.TAG_SOFTWARE, patch.newSoftware)) nonAsciiDowngraded = true
        }

        patch.rawTagRemovals.forEach { tag ->
            if (tag !in PROTECTED_TAGS && tag !in READ_ONLY_TAGS) exif.setAttribute(tag, null)
        }
        patch.rawTagOverrides.forEach { (tag, value) ->
            if (tag !in PROTECTED_TAGS && tag !in READ_ONLY_TAGS) {
                when {
                    tag == ExifInterface.TAG_XMP -> {
                        if (!setUtf8XmpAttribute(exif, value)) nonAsciiDowngraded = true
                    }
                    tag in TEXT_TAGS -> {
                        if (!setUtf8Attribute(exif, tag, value)) nonAsciiDowngraded = true
                    }
                    else -> exif.setAttribute(tag, value)
                }
            }
        }

        // 恢复强制保护的方向与色彩空间标签
        if (savedOrientation != null) {
            exif.setAttribute(ExifInterface.TAG_ORIENTATION, savedOrientation)
        }
        if (savedColorSpace != null) {
            exif.setAttribute(ExifInterface.TAG_COLOR_SPACE, savedColorSpace)
        }
        val warnings = buildList {
            if (nonAsciiDowngraded) add(appStrings().nonAsciiFallbackWarning)
            xmpWarning?.let { add(it) }
        }
        return warnings.takeIf { it.isNotEmpty() }?.joinToString(" ")
    }

    /**
     * 分项隐私清理时清掉 XMP 里的同类副本；删不掉或写不回都返回可解释警告，不谎报清理成功。
     */
    private fun cleanXmpForScopes(exif: ExifInterface, patch: MetadataPatch): String? {
        val properties = buildSet {
            if (patch.clearsLocationMetadata()) addAll(XmpCleanCatalog.LOCATION)
            if (patch.clearsTimeMetadata()) addAll(XmpCleanCatalog.TIME)
            if (patch.clearsDeviceMetadata()) addAll(XmpCleanCatalog.DEVICE)
        }
        if (properties.isEmpty()) return null
        val raw = exif.getAttribute(ExifInterface.TAG_XMP)?.takeIf { it.isNotBlank() } ?: return null
        val result = XmpCleaner.clean(raw, properties)
        if (result.xmp == raw) {
            // 一个都没删掉却仍能匹配到属性名：结构超出定点删除能力，必须提示可能残留
            return if (result.unresolved.isEmpty()) {
                null
            } else {
                appStrings().xmpCleanupResidualWarning(result.unresolved.toList())
            }
        }
        if (!setUtf8XmpAttribute(exif, result.xmp)) return appStrings().xmpCleanupFailedWarning
        return if (result.unresolved.isEmpty()) {
            null
        } else {
            appStrings().xmpCleanupResidualWarning(result.unresolved.toList())
        }
    }

    /**
     * 同步 MediaStore 拍摄时间与文件 mtime（EXIF 本体已写成功后的补充动作）。
     * 失败返回可解释警告，不再静默吞掉——否则「写入成功但相册排序没变」无从解释（铁律 6）。
     */
    private fun syncMediaStoreTimestamps(uri: Uri, patch: MetadataPatch, offsetTime: String?): String? {
        val epochMs = parseExifDateToEpochMs(patch.newDateTimeOriginal, offsetTime) ?: return null
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DATE_TAKEN, epochMs)
            put(MediaStore.Images.Media.DATE_MODIFIED, epochMs / 1000L)
        }
        var updateFailed = false
        try {
            contentResolver.update(uri, values, null, null)
        } catch (_: Throwable) {
            updateFailed = true
        }

        var fileFailed = false
        val filePath = queryMediaStoreDataPath(uri)
        if (!filePath.isNullOrBlank()) {
            try {
                val targetFile = File(filePath)
                if (targetFile.exists() && targetFile.canWrite()) {
                    fileFailed = !targetFile.setLastModified(epochMs)
                }
            } catch (_: Throwable) {
                fileFailed = true
            }
        }
        return if (updateFailed || fileFailed) appStrings().mediaStoreTimestampSyncWarning else null
    }

    /** 撤销时间修改时直接按快照保存的原始 epochMs 恢复 MediaStore 时间与文件 mtime。 */
    private fun restoreMediaStoreTimestamps(uri: Uri, timestamps: RestoredTimestamps): String? {
        val values = ContentValues().apply {
            if (timestamps.dateTakenMs != null) {
                put(MediaStore.Images.Media.DATE_TAKEN, timestamps.dateTakenMs)
            } else {
                putNull(MediaStore.Images.Media.DATE_TAKEN)
            }
            if (timestamps.dateModifiedMs != null) {
                put(MediaStore.Images.Media.DATE_MODIFIED, timestamps.dateModifiedMs / 1000L)
            }
        }
        var updateFailed = false
        try {
            contentResolver.update(uri, values, null, null)
        } catch (_: Throwable) {
            updateFailed = true
        }

        var fileFailed = false
        val modifiedMs = timestamps.dateModifiedMs
        if (modifiedMs != null) {
            val filePath = queryMediaStoreDataPath(uri)
            if (!filePath.isNullOrBlank()) {
                try {
                    val targetFile = File(filePath)
                    if (targetFile.exists() && targetFile.canWrite()) {
                        fileFailed = !targetFile.setLastModified(modifiedMs)
                    }
                } catch (_: Throwable) {
                    fileFailed = true
                }
            }
        }
        return if (updateFailed || fileFailed) appStrings().mediaStoreTimestampSyncWarning else null
    }

    private data class RenameOutcome(
        val newUri: Uri? = null,
        val warning: String? = null,
    )

    /**
     * 按拍摄时间重命名文件。
     * 返回 [RenameOutcome]：无变化时两者皆空；失败时给出中文原因，避免「保存成功但名字没变」。
     */
    private fun renameMediaToShootingTime(
        asset: PhotoAssetRef,
        targetUri: Uri,
        patch: MetadataPatch,
    ): RenameOutcome {
        val effectiveExifTime = patch.newDateTimeOriginal
            ?: runCatching {
                contentResolver.openInputStream(targetUri)?.use { stream ->
                    val exif = ExifInterface(stream)
                    ExifDateTimeUtils.pickCaptureTime(
                        explicit = null,
                        dateTimeOriginal = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL),
                        digitized = exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED),
                        modify = exif.getAttribute(ExifInterface.TAG_DATETIME),
                    )
                }
            }.getOrNull()
        val newName = ExifDateTimeUtils.buildShootingTimeFileName(effectiveExifTime, asset.fileName)
            ?: return RenameOutcome(warning = appStrings().renameSkippedNoTimeWarning)
        if (newName == asset.fileName) return RenameOutcome()

        return when {
            isWritableMediaStoreUri(targetUri) -> {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, newName)
                }
                val updatedRows = runCatching {
                    contentResolver.update(targetUri, values, null, null)
                }.getOrNull()
                if (updatedRows != null && updatedRows > 0) {
                    RenameOutcome()
                } else {
                    RenameOutcome(warning = appStrings().renameMediaStoreRejectedWarning(newName))
                }
            }
            isDirectSafDocumentUri(context, targetUri) -> {
                val renamedUri = runCatching {
                    DocumentsContract.renameDocument(contentResolver, targetUri, newName)
                }.getOrNull()
                if (renamedUri != null) {
                    RenameOutcome(newUri = renamedUri)
                } else {
                    RenameOutcome(warning = appStrings().renameProviderRejectedWarning(newName))
                }
            }
            else -> RenameOutcome(warning = appStrings().renameUnsupportedSourceWarning)
        }
    }

    private fun queryOpenableDisplayName(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.takeIf { it.isNotBlank() } else null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private data class MediaStoreInfo(
        val dateTakenMs: Long? = null,
        val dateModifiedMs: Long? = null,
        val sizeBytes: Long? = null,
        val displayName: String? = null,
    )

    private fun queryMediaStoreInfo(uri: Uri): MediaStoreInfo {
        val targetUri = resolveDocumentMediaStoreUri(context, uri) ?: uri
        if (!isMediaStoreUri(targetUri)) return MediaStoreInfo()
        val projection = arrayOf(
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DISPLAY_NAME,
        )
        return runCatching {
            contentResolver.query(targetUri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val dateTaken = cursor.getLong(0).takeIf { it > 0L }
                    val dateModifiedSec = cursor.getLong(1).takeIf { it > 0L }
                    val size = cursor.getLong(2).takeIf { it > 0L }
                    val name = cursor.getString(3)?.takeIf { it.isNotBlank() }
                    MediaStoreInfo(
                        dateTakenMs = dateTaken,
                        dateModifiedMs = dateModifiedSec?.times(1000L),
                        sizeBytes = size,
                        displayName = name,
                    )
                } else {
                    MediaStoreInfo()
                }
            }
        }.getOrNull() ?: MediaStoreInfo()
    }

    @Suppress("DEPRECATION")
    private fun queryMediaStoreDataPath(uri: Uri): String? {
        if (!isMediaStoreUri(uri)) return null
        return runCatching {
            contentResolver.query(uri, arrayOf(MediaStore.Images.Media.DATA), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private fun queryAssetSizeFallback(uri: Uri): Long? {
        return runCatching {
            contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                afd.length.takeIf { it > 0L }
            }
        }.getOrNull()
    }

    private fun resolveOriginalReadUri(uri: Uri): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            context.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) == PackageManager.PERMISSION_GRANTED
        ) {
            val mediaUri = resolveDocumentMediaStoreUri(context, uri)
            if (mediaUri != null) {
                return runCatching { MediaStore.setRequireOriginal(mediaUri) }.getOrDefault(uri)
            }
        }
        return uri
    }

    private fun clearGpsTags(exif: ExifInterface) {
        GPS_TAGS.forEach { exif.setAttribute(it, null) }
    }

    private fun clearTimeTags(exif: ExifInterface) {
        TIME_TAGS.forEach { exif.setAttribute(it, null) }
    }

    private fun clearDeviceTags(exif: ExifInterface) {
        DEVICE_TAGS.forEach { exif.setAttribute(it, null) }
    }

    private fun extractRawTags(
        exif: ExifInterface,
        asset: PhotoAssetRef,
        structured: StructuredMetadata,
        xmpString: String,
        isMotionPhoto: Boolean,
        canWrite: Boolean,
    ): List<RawMetadataTag> {
        val tags = mutableListOf<RawMetadataTag>()
        INSPECTED_TAGS.forEach { (group, tag) ->
            val value = when {
                tag == ExifInterface.TAG_USER_COMMENT ->
                    decodeUserCommentBytes(runCatching { exif.getAttributeBytes(tag) }.getOrNull())
                        ?: exif.getAttribute(tag)
                tag in TEXT_TAGS -> readExifTextAttribute(exif, tag)
                else -> exif.getAttribute(tag)
            } ?: return@forEach
            tags += RawMetadataTag(
                group = group,
                key = tag,
                displayValue = value,
                rawValue = value,
                isWritable = canWrite && tag !in PROTECTED_TAGS && tag !in NON_ROUNDTRIP_TAGS && tag !in READ_ONLY_TAGS,
            )
        }

        if (xmpString.isNotBlank()) {
            val truncated = if (xmpString.length > 240) "${xmpString.take(240)}…" else xmpString
            tags += RawMetadataTag(
                group = "XMP",
                key = ExifInterface.TAG_XMP,
                displayValue = truncated,
                rawValue = xmpString,
                // XMP 在 ALL_CLEANABLE_TAGS 中会被清理，必须可写才能在撤销时恢复
                isWritable = canWrite,
            )
        }

        tags += fileAssetTag("File:Name", asset.fileName)
        tags += fileAssetTag("File:MimeType", asset.mimeType)
        structured.fileSizeBytes?.let { size ->
            tags += fileAssetTag("File:SizeBytes", size.toString())
        }
        structured.assetCreationEpochMs?.let { taken ->
            tags += fileAssetTag("Asset:DateTakenEpochMs", taken.toString())
        }
        structured.fileModifiedEpochMs?.let { modified ->
            tags += fileAssetTag("Asset:DateModifiedEpochMs", modified.toString())
        }
        tags += fileAssetTag("Asset:MotionPhoto", isMotionPhoto.toString())

        return tags
    }

    private fun extractNonRestorableTags(exif: ExifInterface): Set<String> = buildSet {
        (NON_ROUNDTRIP_TAGS + READ_ONLY_TAGS + UNINSPECTED_NON_ROUNDTRIP_TAGS).forEach { tag ->
            val present = runCatching {
                exif.hasAttribute(tag) || (exif.getAttributeBytes(tag)?.isNotEmpty() == true)
            }.getOrDefault(false)
            if (present) add(tag)
        }
    }

    /** File/Asset 维度的只读展示项：不可写、仅随读取结果展示（此前 6 段样板收敛于此）。 */
    private fun fileAssetTag(key: String, value: String) = RawMetadataTag(
        group = "File/Asset",
        key = key,
        displayValue = value,
        rawValue = value,
        isWritable = false,
    )

    private fun buildNewFileName(originalName: String): String {
        val dotIndex = originalName.lastIndexOf('.')
        return if (dotIndex > 0) {
            "${originalName.substring(0, dotIndex)}_edited${originalName.substring(dotIndex)}"
        } else {
            "${originalName}_edited.jpg"
        }
    }

    private fun parseExifDateToEpochMs(exifDate: String?, offsetTime: String?): Long? {
        if (exifDate.isNullOrBlank()) return null
        val format = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).apply {
            timeZone = if (!offsetTime.isNullOrBlank()) {
                TimeZone.getTimeZone("GMT$offsetTime")
            } else {
                TimeZone.getDefault()
            }
        }
        return runCatching { format.parse(exifDate)?.time }.getOrNull()
    }

    companion object {
        private const val IFD_FORMAT_STRING = 2

        /**
         * 需要按「字节 → 多编码探测」读取的文本类 STRING 标签。
         * androidx ExifInterface 对 STRING 类型一律按 US-ASCII 解码，中文会变成 `??????`。
         */
        internal val TEXT_TAGS = setOf(
            ExifInterface.TAG_ARTIST,
            ExifInterface.TAG_SOFTWARE,
            ExifInterface.TAG_COPYRIGHT,
            ExifInterface.TAG_IMAGE_DESCRIPTION,
            ExifInterface.TAG_CAMERA_OWNER_NAME,
            ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MODEL,
            ExifInterface.TAG_LENS_MAKE,
            ExifInterface.TAG_LENS_MODEL,
        )

        /** 读得出但写不回原字节的标签：撤销时不参与快照恢复，避免把二进制/带头的字段写坏。 */
        internal val NON_ROUNDTRIP_TAGS = setOf(ExifInterface.TAG_USER_COMMENT)

        /** 参与清理但因二进制格式风险不进快照的标签：存在时撤销需警告用户无法恢复。 */
        private val UNINSPECTED_NON_ROUNDTRIP_TAGS = setOf(
            ExifInterface.TAG_MAKER_NOTE,
            ExifInterface.TAG_GPS_VERSION_ID,
            ExifInterface.TAG_GPS_PROCESSING_METHOD,
            ExifInterface.TAG_GPS_AREA_INFORMATION,
        )

        private val GB18030: Charset? = runCatching { Charset.forName("GB18030") }.getOrNull()

        /**
         * 解码 EXIF 文本标签的原始字节。
         *
         * 探测顺序：UTF-8 BOM → UTF-16 BOM → UTF-16 零字节分布 → UTF-8 严格解码 → GB18030。
         * UTF-8 之外的兜底是为了兼容国产相机/修图 App 写入的 GBK 文本，以及部分工具写入的 UTF-16。
         * 全部失败时返回 null，由调用方退回 `ExifInterface.getAttribute`（ASCII）。
         */
        internal fun decodeExifTextBytes(rawBytes: ByteArray?): String? {
            if (rawBytes == null || rawBytes.isEmpty()) return null

            if (rawBytes.size >= 3 &&
                rawBytes[0] == 0xEF.toByte() &&
                rawBytes[1] == 0xBB.toByte() &&
                rawBytes[2] == 0xBF.toByte()
            ) {
                return decodeStrict(rawBytes.copyOfRange(3, rawBytes.size), Charsets.UTF_8)
            }
            if (rawBytes.size >= 2) {
                if (rawBytes[0] == 0xFF.toByte() && rawBytes[1] == 0xFE.toByte()) {
                    return decodeUtf16(rawBytes, littleEndian = true)
                }
                if (rawBytes[0] == 0xFE.toByte() && rawBytes[1] == 0xFF.toByte()) {
                    return decodeUtf16(rawBytes, littleEndian = false)
                }
            }

            var end = rawBytes.size
            while (end > 0 && rawBytes[end - 1] == 0.toByte()) end -= 1
            if (end <= 0) return null
            val trimmed = rawBytes.copyOfRange(0, end)

            // 先尝试严格 UTF-8（ASCII+尾 NUL 如 "Canon\0" 必直接命中，避免误判为 UTF-16LE）
            decodeStrict(trimmed, Charsets.UTF_8)
                ?.takeIf { decoded -> decoded.none { it == '\u0000' } }
                ?.let { return it }

            detectUtf16Endianness(rawBytes)?.let { littleEndian ->
                return decodeUtf16(rawBytes, littleEndian)
            }

            GB18030?.let { charset ->
                decodeStrict(trimmed, charset)
                    ?.takeIf { decoded -> decoded.none(::isUnprintableChar) }
                    ?.let { return it }
            }
            return null
        }

        /**
         * EXIF `UserComment` 前 8 字节是字符集头（`ASCII\0\0\0` / `UNICODE\0` / `JIS\0\0\0\0\0`），
         * 需要先剥掉再按实际编码解码，否则中文同样会显示成 `??????`。
         * 规范里 `UNICODE` 是 UTF-16BE，但 Windows/部分国产工具写的是 LE，按汉字命中率兜底。
         */
        internal fun decodeUserCommentBytes(rawBytes: ByteArray?): String? {
            if (rawBytes == null || rawBytes.isEmpty()) return null
            if (rawBytes.size > 8) {
                val header = String(rawBytes.copyOfRange(0, 8), Charsets.US_ASCII)
                val payload = rawBytes.copyOfRange(8, rawBytes.size)
                if (header.startsWith("UNICODE")) {
                    return decodeUtf16PreferringCjk(payload) ?: decodeExifTextBytes(payload)
                }
                if (header.startsWith("ASCII") || header.startsWith("JIS")) {
                    return decodeExifTextBytes(payload)
                }
            }
            return decodeExifTextBytes(rawBytes)
        }

        /** UTF-16 无 BOM 时两种端序都能「解码成功」，按汉字数量挑更可信的一种（BE 优先）。 */
        private fun decodeUtf16PreferringCjk(rawPayload: ByteArray): String? {
            var end = rawPayload.size
            while (end - 2 >= 0 && rawPayload[end - 1] == 0.toByte() && rawPayload[end - 2] == 0.toByte()) {
                end -= 2
            }
            if (end <= 0) return null
            val payload = rawPayload.copyOfRange(0, end)
            val bigEndian = decodeStrict(payload, Charsets.UTF_16BE)
            val littleEndian = decodeStrict(payload, Charsets.UTF_16LE)
            if (bigEndian == null) return littleEndian
            if (littleEndian == null) return bigEndian
            val bigEndianCjk = bigEndian.count { it.code in 0x4E00..0x9FFF }
            val littleEndianCjk = littleEndian.count { it.code in 0x4E00..0x9FFF }
            return if (littleEndianCjk > bigEndianCjk) littleEndian else bigEndian
        }

        internal fun readExifTextAttribute(exif: ExifInterface, tag: String): String? {
            val rawBytes = runCatching { exif.getAttributeBytes(tag) }.getOrNull()
            return decodeExifTextBytes(rawBytes) ?: exif.getAttribute(tag)
        }

        private fun decodeStrict(bytes: ByteArray, charset: Charset): String? {
            if (bytes.isEmpty()) return null
            return runCatching {
                charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString()
            }.getOrNull()
        }

        private fun isUnprintableChar(ch: Char): Boolean =
            ch.isISOControl() && ch != '\t' && ch != '\n' && ch != '\r'

        /** 无 BOM 的 UTF-16：ASCII 字符占一半 0x00，按零字节落在奇/偶位判断端序。 */
        private fun detectUtf16Endianness(bytes: ByteArray): Boolean? {
            if (bytes.size < 4 || bytes.size % 2 != 0) return null
            var oddZeros = 0
            var evenZeros = 0
            for (index in bytes.indices) {
                if (bytes[index] == 0.toByte()) {
                    if (index % 2 == 0) evenZeros++ else oddZeros++
                }
            }
            val half = bytes.size / 2
            val minZeros = maxOf(2, (half + 2) / 3)
            return when {
                oddZeros >= minZeros && evenZeros == 0 -> true
                evenZeros >= minZeros && oddZeros == 0 -> false
                else -> null
            }
        }

        private fun decodeUtf16(bytes: ByteArray, littleEndian: Boolean): String? {
            val hasBom = bytes.size >= 2 && (
                (bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) ||
                    (bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte())
                )
            val start = if (hasBom) 2 else 0
            var end = bytes.size
            while (end - 2 >= start && bytes[end - 1] == 0.toByte() && bytes[end - 2] == 0.toByte()) {
                end -= 2
            }
            if (end - start < 2) return null
            val charset = if (littleEndian) Charsets.UTF_16LE else Charsets.UTF_16BE
            return decodeStrict(bytes.copyOfRange(start, end), charset)
        }

        /**
         * androidx ExifInterface.setAttribute 对 STRING 标签按 US-ASCII 编码，非 ASCII 字符会被写成 '?'；
         * 含非 ASCII 字符时替换为等价的 UTF-8 字节 ExifAttribute，兼容主流相册与 EXIF 工具。
         */
        private const val IFD_FORMAT_BYTE = 1

        private val exifAttributeCtor by lazy {
            runCatching {
                val attrClass = Class.forName("androidx.exifinterface.media.ExifInterface\$ExifAttribute")
                attrClass.getDeclaredConstructor(
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    ByteArray::class.java,
                ).apply { isAccessible = true }
            }.getOrNull()
        }

        private val exifAttributesField by lazy {
            runCatching {
                ExifInterface::class.java.getDeclaredField("mAttributes").apply { isAccessible = true }
            }.getOrNull()
        }

        private val exifSeparateXmpField by lazy {
            runCatching {
                ExifInterface::class.java.getDeclaredField("mXmpFromSeparateMarker").apply { isAccessible = true }
            }.getOrNull()
        }

        /**
         * 按 UTF-8 字节写入 STRING 标签（androidx 默认按 US-ASCII，中文会写成 `?`）。
         * @return true 表示无需降级或 UTF-8 字节替换成功；false 表示反射不可用/替换失败，
         * 调用方要把降级作为警告带回（铁律 6），不能再静默。
         */
        @Suppress("UNCHECKED_CAST")
        internal fun setUtf8Attribute(exif: ExifInterface, tag: String, value: String): Boolean {
            exif.setAttribute(tag, value)
            if (value.none { it.code > 0x7F }) return true
            return try {
                val ctor = exifAttributeCtor ?: return false
                val field = exifAttributesField ?: return false
                val utf8Bytes = (value + '\u0000').toByteArray(Charsets.UTF_8)
                val utf8Attr = ctor.newInstance(IFD_FORMAT_STRING, utf8Bytes.size, utf8Bytes)
                replaceExifAttribute(exif, tag, utf8Attr, field)
            } catch (_: Throwable) {
                // 反射不可用时保留默认 setAttribute 行为，避免崩溃；由返回值向上传递降级
                false
            }
        }

        /** XMP 走独立 marker 字段 + 属性表双替换；返回值语义同 [setUtf8Attribute]。 */
        @Suppress("UNCHECKED_CAST")
        internal fun setUtf8XmpAttribute(exif: ExifInterface, value: String): Boolean {
            exif.setAttribute(ExifInterface.TAG_XMP, value)
            if (value.none { it.code > 0x7F }) return true
            return try {
                val ctor = exifAttributeCtor ?: return false
                val utf8Bytes = value.toByteArray(Charsets.UTF_8)
                val utf8Attr = ctor.newInstance(IFD_FORMAT_BYTE, utf8Bytes.size, utf8Bytes)
                exifSeparateXmpField?.let { sepField ->
                    if (sepField.get(exif) != null) {
                        sepField.set(exif, utf8Attr)
                    }
                }
                val field = exifAttributesField ?: return false
                replaceExifAttribute(exif, ExifInterface.TAG_XMP, utf8Attr, field)
            } catch (_: Throwable) {
                false
            }
        }

        /** 把 mAttributes 表里的 [tag] 替换为 [attr]；返回是否至少替换到一处。 */
        @Suppress("UNCHECKED_CAST")
        private fun replaceExifAttribute(
            exif: ExifInterface,
            tag: String,
            attr: Any,
            field: java.lang.reflect.Field,
        ): Boolean {
            val maps = field.get(exif) as? Array<MutableMap<String, Any>> ?: return false
            var replaced = false
            for (map in maps) {
                if (map.containsKey(tag)) {
                    map[tag] = attr
                    replaced = true
                }
            }
            return replaced
        }


        fun isMediaStoreUri(uri: Uri): Boolean {
            return uri.scheme == ContentResolver.SCHEME_CONTENT && uri.authority == MediaStore.AUTHORITY
        }

        /** 可原地写的 MediaStore URI：排除系统 Photo Picker 等只读代理段。 */
        fun isWritableMediaStoreUri(uri: Uri): Boolean {
            if (!isMediaStoreUri(uri)) return false
            val firstSegment = uri.pathSegments.firstOrNull()
            return firstSegment != "picker" && firstSegment != "picker_get_content"
        }

        /**
         * 将 SAF 文档选择器返回的媒体文档 URI（如 com.android.providers.media.documents/document/image:12345）
         * 还原为真实 MediaStore URI，供 MediaStore.createWriteRequest 与原地写入使用。
         */
        fun resolveDocumentMediaStoreUri(context: Context, uri: Uri): Uri? {
            if (isWritableMediaStoreUri(uri)) return uri
            // 系统 Photo Picker 代理 URI 严格保持只读，不通过 getMediaUri 旁路还原
            if (isMediaStoreUri(uri)) return null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val viaApi = runCatching { MediaStore.getMediaUri(context, uri) }.getOrNull()
                if (viaApi != null && isWritableMediaStoreUri(viaApi)) {
                    return viaApi
                }
            }
            if (uri.authority == "com.android.providers.media.documents") {
                val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
                    ?: uri.lastPathSegment
                val mediaId = docId
                    ?.substringAfterLast(':', missingDelimiterValue = "")
                    ?.toLongOrNull()
                    ?.takeIf { it > 0L }
                if (mediaId != null) {
                    return ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, mediaId)
                }
            }
            return null
        }

        fun isDirectSafDocumentUri(context: Context, uri: Uri): Boolean {
            if (uri.scheme != ContentResolver.SCHEME_CONTENT) return false
            if (uri.authority == MediaStore.AUTHORITY) return false
            return DocumentsContract.isDocumentUri(context, uri) ||
                uri.authority?.endsWith(".documents") == true
        }

        /**
         * SAF 文档是否真的可写：只看 URI 形状会把只读文档也算成可写，
         * 必须读 `DocumentsContract.Document.COLUMN_FLAGS` 的 `FLAG_SUPPORTS_WRITE`。
         */
        fun safDocumentSupportsWrite(context: Context, uri: Uri): Boolean {
            if (!isDirectSafDocumentUri(context, uri)) return false
            return runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(DocumentsContract.Document.COLUMN_FLAGS),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    cursor.moveToFirst() &&
                        (cursor.getInt(0) and DocumentsContract.Document.FLAG_SUPPORTS_WRITE) != 0
                } ?: false
            }.getOrDefault(false)
        }

        /** 探测是否已持有可写权限：能 open("rw") 就不必再拉系统授权弹窗。 */
        fun canOpenWritableDescriptor(context: Context, uri: Uri): Boolean = runCatching {
            context.contentResolver.openFileDescriptor(uri, "rw")?.use { true } ?: false
        }.getOrDefault(false)

        fun canAttemptInPlaceWrite(context: Context, uri: Uri): Boolean {
            return isWritableMediaStoreUri(uri) ||
                resolveDocumentMediaStoreUri(context, uri) != null ||
                safDocumentSupportsWrite(context, uri)
        }

        fun canManageMedia(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
            return runCatching { MediaStore.canManageMedia(context) }.getOrDefault(false)
        }

        /** 保留唯一的转发便捷入口（MainActivity / 相册源在用）；其余格式判断直接走 [ImageFormatCatalog]。 */
        fun isInPlaceWritableFormat(mimeType: String, fileName: String): Boolean =
            ImageFormatCatalog.isInPlaceWritableFormat(mimeType, fileName)

        // 裸名清单统一来自 commonMain 的 ExifTagCatalog；androidx ExifInterface 的
        // TAG_* 常量值与目录裸名完全一致，两者可互为替换（见 ExifTagCatalogTest）。
        private val PROTECTED_TAGS: Set<String> = ExifTagCatalog.PROTECTED_TAG_NAMES

        /** 业务约定只读标签（不提供时区编辑；隐私清理 TIME 模式仍可按 TIME_TAGS 清除）。 */
        private val READ_ONLY_TAGS: Set<String> = ExifTagCatalog.READ_ONLY_TAG_NAMES

        private val GPS_TAGS: List<String> = ExifTagCatalog.GPS_TAG_NAMES.toList()

        private val TIME_TAGS: List<String> = ExifTagCatalog.TIME_TAG_NAMES.toList()

        private val DEVICE_TAGS: List<String> = ExifTagCatalog.DEVICE_TAG_NAMES.toList()

        private val ALL_CLEANABLE_TAGS = (GPS_TAGS + TIME_TAGS + DEVICE_TAGS + listOf(
            ExifInterface.TAG_EXPOSURE_TIME,
            ExifInterface.TAG_F_NUMBER,
            ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
            ExifInterface.TAG_FOCAL_LENGTH,
            ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
            ExifInterface.TAG_FLASH,
            ExifInterface.TAG_WHITE_BALANCE,
            ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
            ExifInterface.TAG_METERING_MODE,
            ExifInterface.TAG_IMAGE_DESCRIPTION,
            ExifInterface.TAG_SUBJECT_LOCATION,
            ExifInterface.TAG_SUBJECT_AREA,
            ExifInterface.TAG_IMAGE_UNIQUE_ID,
            ExifInterface.TAG_MAKER_NOTE,
            ExifInterface.TAG_XMP,
        )).distinct()

        /**
         * 快照捕获集合。只收录能安全做「字符串 → 原字节」往返的标签
         * （TAG_XMP 在 extractRawTags 单独捕获）。
         * MakerNote / GPSVersionID / GPSProcessingMethod / GPSAreaInformation 是二进制或
         * 未定义格式，ExifInterface 只能按字符串读写，放进快照会在撤销时破坏原始字节，
         * 因此不纳入；它们仍保留在 ALL_CLEANABLE_TAGS 中用于隐私清理。
         */
        private val INSPECTED_TAGS = listOf(
            "EXIF" to ExifInterface.TAG_DATETIME_ORIGINAL,
            "EXIF" to ExifInterface.TAG_DATETIME_DIGITIZED,
            "TIFF" to ExifInterface.TAG_DATETIME,
            "EXIF" to ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
            "EXIF" to ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
            "EXIF" to ExifInterface.TAG_OFFSET_TIME,
            "EXIF" to ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
            "EXIF" to ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
            "EXIF" to ExifInterface.TAG_SUBSEC_TIME,
            "TIFF" to ExifInterface.TAG_MAKE,
            "TIFF" to ExifInterface.TAG_MODEL,
            "EXIF" to ExifInterface.TAG_LENS_MAKE,
            "EXIF" to ExifInterface.TAG_LENS_MODEL,
            "EXIF" to ExifInterface.TAG_BODY_SERIAL_NUMBER,
            "EXIF" to ExifInterface.TAG_CAMERA_OWNER_NAME,
            "EXIF" to ExifInterface.TAG_LENS_SERIAL_NUMBER,
            "EXIF" to ExifInterface.TAG_FOCAL_LENGTH,
            "EXIF" to ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
            "EXIF" to ExifInterface.TAG_EXPOSURE_TIME,
            "EXIF" to ExifInterface.TAG_F_NUMBER,
            "EXIF" to ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
            "EXIF" to ExifInterface.TAG_FLASH,
            "EXIF" to ExifInterface.TAG_WHITE_BALANCE,
            "EXIF" to ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
            "EXIF" to ExifInterface.TAG_METERING_MODE,
            "EXIF" to ExifInterface.TAG_SUBJECT_LOCATION,
            "EXIF" to ExifInterface.TAG_SUBJECT_AREA,
            "TIFF" to ExifInterface.TAG_IMAGE_DESCRIPTION,
            "EXIF" to ExifInterface.TAG_IMAGE_UNIQUE_ID,
            "TIFF" to ExifInterface.TAG_SOFTWARE,
            "TIFF" to ExifInterface.TAG_ARTIST,
            "TIFF" to ExifInterface.TAG_COPYRIGHT,
            "TIFF" to ExifInterface.TAG_ORIENTATION,
            "EXIF" to ExifInterface.TAG_COLOR_SPACE,
            "EXIF" to ExifInterface.TAG_IMAGE_WIDTH,
            "EXIF" to ExifInterface.TAG_IMAGE_LENGTH,
            "EXIF" to ExifInterface.TAG_USER_COMMENT,
            "GPS" to ExifInterface.TAG_GPS_LATITUDE,
            "GPS" to ExifInterface.TAG_GPS_LATITUDE_REF,
            "GPS" to ExifInterface.TAG_GPS_LONGITUDE,
            "GPS" to ExifInterface.TAG_GPS_LONGITUDE_REF,
            "GPS" to ExifInterface.TAG_GPS_ALTITUDE,
            "GPS" to ExifInterface.TAG_GPS_ALTITUDE_REF,
            "GPS" to ExifInterface.TAG_GPS_TIMESTAMP,
            "GPS" to ExifInterface.TAG_GPS_DATESTAMP,
            "GPS" to ExifInterface.TAG_GPS_SATELLITES,
            "GPS" to ExifInterface.TAG_GPS_STATUS,
            "GPS" to ExifInterface.TAG_GPS_MEASURE_MODE,
            "GPS" to ExifInterface.TAG_GPS_DOP,
            "GPS" to ExifInterface.TAG_GPS_SPEED,
            "GPS" to ExifInterface.TAG_GPS_SPEED_REF,
            "GPS" to ExifInterface.TAG_GPS_TRACK,
            "GPS" to ExifInterface.TAG_GPS_TRACK_REF,
            "GPS" to ExifInterface.TAG_GPS_IMG_DIRECTION,
            "GPS" to ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
            "GPS" to ExifInterface.TAG_GPS_MAP_DATUM,
            "GPS" to ExifInterface.TAG_GPS_DEST_LATITUDE,
            "GPS" to ExifInterface.TAG_GPS_DEST_LATITUDE_REF,
            "GPS" to ExifInterface.TAG_GPS_DEST_LONGITUDE,
            "GPS" to ExifInterface.TAG_GPS_DEST_LONGITUDE_REF,
            // 与 ExifTagCatalog.GPS_TAG_NAMES 对齐：这几项已参与隐私清理，必须能被捕获与撤销
            "GPS" to ExifInterface.TAG_GPS_DEST_BEARING,
            "GPS" to ExifInterface.TAG_GPS_DEST_BEARING_REF,
            "GPS" to ExifInterface.TAG_GPS_DEST_DISTANCE,
            "GPS" to ExifInterface.TAG_GPS_DEST_DISTANCE_REF,
            "GPS" to ExifInterface.TAG_GPS_DIFFERENTIAL,
            "GPS" to ExifInterface.TAG_GPS_H_POSITIONING_ERROR,
        )
    }
}