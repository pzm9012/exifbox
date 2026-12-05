package com.fmyron.exifbox.platform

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
import com.fmyron.exifbox.domain.SaveMode
import com.fmyron.exifbox.domain.SaveResult
import com.fmyron.exifbox.domain.StructuredMetadata
import com.fmyron.exifbox.domain.usecase.ExifDateTimeUtils
import com.fmyron.exifbox.domain.usecase.ImageFormatCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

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
            ?: error("无法打开文件流: ${asset.uriOrPath}")

        val latLong = exif.latLong
        val xmpString = exif.getAttribute(ExifInterface.TAG_XMP).orEmpty()
        val isMotionPhoto = xmpString.contains("MotionPhoto", ignoreCase = true) ||
            xmpString.contains("MicroVideo", ignoreCase = true)

        val mediaInfo = queryMediaStoreInfo(uri)
        val resolvedFileSize = mediaInfo.sizeBytes ?: queryAssetSizeFallback(uri)

        val focalLengthFormatted = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)
            .takeIf { it > 0.0 }
            ?.let { mm ->
                val rounded = (mm * 10.0).roundToInt() / 10.0
                "${rounded}mm"
            } ?: exif.getAttribute(ExifInterface.TAG_FOCAL_LENGTH)

        val flashSummary = exif.getAttributeInt(ExifInterface.TAG_FLASH, -1)
            .takeIf { it >= 0 }
            ?.let { flashBits ->
                if ((flashBits and 0x1) != 0) "已闪光" else "未闪光"
            }

        val exposureBiasFormatted = exif.getAttribute(ExifInterface.TAG_EXPOSURE_BIAS_VALUE)
            ?.toDoubleOrNull()
            ?.let { ev ->
                val rounded = (ev * 10.0).roundToInt() / 10.0
                val numStr = if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
                when {
                    rounded > 0.0 -> "+$numStr EV"
                    rounded < 0.0 -> "$numStr EV"
                    else -> "0 EV"
                }
            }

        val whiteBalanceSummary = exif.getAttributeInt(ExifInterface.TAG_WHITE_BALANCE, -1)
            .takeIf { it >= 0 }
            ?.let { wb ->
                when (wb) {
                    ExifInterface.WHITE_BALANCE_AUTO.toInt() -> "自动白平衡"
                    ExifInterface.WHITE_BALANCE_MANUAL.toInt() -> "手动白平衡"
                    else -> null
                }
            }

        val structured = StructuredMetadata(
            dateTimeOriginal = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL),
            createDate = exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED),
            modifyDate = exif.getAttribute(ExifInterface.TAG_DATETIME),
            offsetTimeOriginal = exif.getAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL),
            assetCreationEpochMs = mediaInfo.dateTakenMs,
            fileModifiedEpochMs = mediaInfo.dateModifiedMs,
            latitudeWgs84 = latLong?.getOrNull(0),
            longitudeWgs84 = latLong?.getOrNull(1),
            make = exif.getAttribute(ExifInterface.TAG_MAKE),
            model = exif.getAttribute(ExifInterface.TAG_MODEL),
            lensModel = exif.getAttribute(ExifInterface.TAG_LENS_MODEL),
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
            artist = readUtf8Attribute(exif, ExifInterface.TAG_ARTIST)?.takeIf { it.isNotBlank() },
            software = readUtf8Attribute(exif, ExifInterface.TAG_SOFTWARE)?.takeIf { it.isNotBlank() },
        )

        val inPlaceWritable = isInPlaceWritableFormat(asset.mimeType, asset.fileName)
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
        )
    }

    override suspend fun requestWritePermission(assets: List<PhotoAssetRef>): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && canManageMedia(context)) {
            return true
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val parsedUris = assets.map { Uri.parse(it.uriOrPath) }
            val writableMediaUris = parsedUris
                .mapNotNull { resolveDocumentMediaStoreUri(context, it) }
                .distinct()
            if (writableMediaUris.isNotEmpty()) {
                val pendingIntent = MediaStore.createWriteRequest(contentResolver, writableMediaUris)
                return permissionHost.launchIntentSenderForResult(pendingIntent)
            }
            if (parsedUris.isNotEmpty() && parsedUris.all { isDirectSafDocumentUri(context, it) }) {
                return true
            }
            return false
        }
        if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q) return true
        // API 26-28（传统存储）：改写他人应用的照片需要 WRITE_EXTERNAL_STORAGE 运行时授权
        return permissionHost.requestLegacyWriteStoragePermission()
    }

    override suspend fun applyMetadataPatch(
        asset: PhotoAssetRef,
        patch: MetadataPatch,
        mode: SaveMode,
    ): SaveResult = withContext(Dispatchers.IO) {
        runCatching {
            val sourceUri = Uri.parse(asset.uriOrPath)
            if (isRawFormat(asset.mimeType, asset.fileName)) {
                return@withContext SaveResult(
                    assetId = asset.id,
                    success = false,
                    errorCode = "RAW_READ_ONLY",
                    errorMessage = "RAW 格式（${asset.fileName}）一期锁定为只读查看，防止损坏厂商私有 MakerNote",
                )
            }

            when (mode) {
                SaveMode.MODIFY_ORIGINAL -> {
                    if (!isInPlaceWritableFormat(asset.mimeType, asset.fileName)) {
                        return@withContext SaveResult(
                            assetId = asset.id,
                            success = false,
                            errorCode = "UNSUPPORTED_INPLACE_FORMAT",
                            errorMessage = "当前格式 (${asset.mimeType}) 一期暂不支持原地写入，请选择“存为新图”",
                        )
                    }
                    modifyOriginalInPlace(asset, sourceUri, patch)
                }

                SaveMode.SAVE_AS_NEW -> {
                    if (isHeicFormat(asset.mimeType, asset.fileName)) {
                        return@withContext SaveResult(
                            assetId = asset.id,
                            success = false,
                            errorCode = "ANDROID_HEIC_WRITE_UNSUPPORTED",
                            errorMessage = "Android 端暂不支持写入 HEIC/HEIF 容器（ExifInterface 限制），请改用 iOS 端或等待 Exiv2 支持",
                        )
                    }
                    if (!isSaveAsNewSupportedFormat(asset.mimeType, asset.fileName)) {
                        return@withContext SaveResult(
                            assetId = asset.id,
                            success = false,
                            errorCode = "UNSUPPORTED_FORMAT",
                            errorMessage = "当前格式 (${asset.mimeType}) 一期暂不支持元数据写回",
                        )
                    }
                    saveAsNewCopy(asset, sourceUri, patch)
                }
            }
        }.getOrElse { throwable ->
            val msg = if (isHeicFormat(asset.mimeType, asset.fileName)) {
                "Android ExifInterface 暂不支持写入 HEIC/HEIF 容器，后续将由 Exiv2 补齐（${throwable.message ?: "IO 错误"}）"
            } else {
                throwable.message ?: "写入失败"
            }
            SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = "ANDROID_WRITE_ERROR",
                errorMessage = msg,
            )
        }
    }

    override suspend fun restoreSnapshot(
        asset: PhotoAssetRef,
        beforeBundle: PhotoMetadataBundle,
    ): SaveResult = withContext(Dispatchers.IO) {
        val originalWritableMap = beforeBundle.rawTags
            .filter { it.isWritable }
            .associate { it.key to it.rawValue }

        val tagsToRemove = INSPECTED_TAGS
            .map { it.second }
            .filter { tag -> tag !in PROTECTED_TAGS && tag !in originalWritableMap.keys }

        val restorePatch = MetadataPatch(
            newDateTimeOriginal = beforeBundle.structured.dateTimeOriginal,
            newOffsetTime = beforeBundle.structured.offsetTimeOriginal,
            syncAllTimeFields = false,
            clearLocation = beforeBundle.structured.latitudeWgs84 == null || beforeBundle.structured.longitudeWgs84 == null,
            newLatitudeWgs84 = beforeBundle.structured.latitudeWgs84,
            newLongitudeWgs84 = beforeBundle.structured.longitudeWgs84,
            rawTagOverrides = originalWritableMap,
            rawTagRemovals = tagsToRemove,
        )
        applyMetadataPatch(asset, restorePatch, SaveMode.MODIFY_ORIGINAL)
    }

    private suspend fun modifyOriginalInPlace(
        asset: PhotoAssetRef,
        uri: Uri,
        patch: MetadataPatch,
    ): SaveResult {
        val targetUri = resolveDocumentMediaStoreUri(context, uri) ?: uri
        val canWriteTarget = isWritableMediaStoreUri(targetUri) || isDirectSafDocumentUri(context, targetUri)
        if (!canWriteTarget) {
            return SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = "READ_ONLY_URI",
                errorMessage = "当前来源为只读 URI，仅支持存为新图",
            )
        }
        if (asset.isLiveOrMotionPhoto && patch.clearsAllMetadata()) {
            return SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = "MOTION_PHOTO_PROTECTED",
                errorMessage = "动态照片原地清理全部元数据可能影响尾部视频流，请改用“存为新图”或分项清理",
            )
        }

        if (patch.hasMetadataEdits()) {
            try {
                writeAttributesToUri(targetUri, patch)
            } catch (securityEx: SecurityException) {
                when {
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && isWritableMediaStoreUri(targetUri) -> {
                        val pendingIntent = MediaStore.createWriteRequest(contentResolver, listOf(targetUri))
                        val granted = permissionHost.launchIntentSenderForResult(pendingIntent)
                        if (!granted) {
                            return SaveResult(
                                assetId = asset.id,
                                success = false,
                                errorCode = "PERMISSION_DENIED",
                                errorMessage = "未获得原图修改授权",
                            )
                        }
                        writeAttributesToUri(targetUri, patch)
                    }
                    Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && securityEx is RecoverableSecurityException -> {
                        val granted = permissionHost.launchIntentSenderForResult(securityEx.userAction.actionIntent)
                        if (!granted) {
                            return SaveResult(
                                assetId = asset.id,
                                success = false,
                                errorCode = "PERMISSION_DENIED",
                                errorMessage = "未获得原图修改授权",
                            )
                        }
                        writeAttributesToUri(targetUri, patch)
                    }
                    else -> throw securityEx
                }
            }

            if (isWritableMediaStoreUri(targetUri)) {
                syncMediaStoreTimestamps(targetUri, patch)
            }
        }

        val renamedUri = if (patch.renameToShootingTime) {
            renameMediaToShootingTime(asset, targetUri, patch)
        } else {
            null
        }
        return SaveResult(
            assetId = asset.id,
            success = true,
            newAssetId = renamedUri?.takeIf { it.toString() != asset.uriOrPath }?.toString(),
        )
    }

    private fun writeAttributesToUri(uri: Uri, patch: MetadataPatch) {
        contentResolver.openFileDescriptor(uri, "rw")?.use { pfd ->
            val exif = ExifInterface(pfd.fileDescriptor)
            applyPatchToExif(exif, patch)
            exif.saveAttributes()
        } ?: error("无法以读写模式打开原图句柄")
    }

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
                } ?: error("无法读取原图字节流")

            // 2. 在临时文件上修改元数据
            val exif = ExifInterface(tempFile)
            applyPatchToExif(exif, patch)
            exif.saveAttributes()

            // 3. 通过 MediaStore IS_PENDING 原子写入新图
            val sourceInfo = queryMediaStoreInfo(sourceUri)
            val isTimeCleared = patch.clearsTimeMetadata() && patch.newDateTimeOriginal == null
            val epochMs = when {
                patch.newDateTimeOriginal != null ->
                    parseExifDateToEpochMs(patch.newDateTimeOriginal, patch.newOffsetTime)
                isTimeCleared -> null
                else -> sourceInfo.dateTakenMs
            }

            val newDisplayName = if (patch.renameToShootingTime) {
                val effectiveExifTime = patch.newDateTimeOriginal
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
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
                ?: error("MediaStore 创建新记录失败")
            insertedUri = createdUri

            contentResolver.openOutputStream(createdUri)?.use { out ->
                tempFile.inputStream().use { input -> input.copyTo(out) }
            } ?: error("无法写入新图输出流")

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

    private fun applyPatchToExif(exif: ExifInterface, patch: MetadataPatch) {
        // 保护红线：提前备份方向与色彩空间标签，防止隐私全清理导致照片倒转或发灰
        val savedOrientation = exif.getAttribute(ExifInterface.TAG_ORIENTATION)
        val savedColorSpace = exif.getAttribute(ExifInterface.TAG_COLOR_SPACE)

        if (patch.clearsAllMetadata()) {
            ALL_CLEANABLE_TAGS.forEach { tag -> exif.setAttribute(tag, null) }
        } else {
            if (patch.clearsLocationMetadata()) clearGpsTags(exif)
            if (patch.clearsTimeMetadata()) clearTimeTags(exif)
            if (patch.clearsDeviceMetadata()) clearDeviceTags(exif)
        }

        patch.newDateTimeOriginal?.let { exifDate ->
            exif.setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, exifDate)
            if (patch.syncAllTimeFields) {
                exif.setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, exifDate)
                exif.setAttribute(ExifInterface.TAG_DATETIME, exifDate)
            }
        }

        patch.newOffsetTime?.let { offset ->
            exif.setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, offset)
            if (patch.syncAllTimeFields) {
                exif.setAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED, offset)
                exif.setAttribute(ExifInterface.TAG_OFFSET_TIME, offset)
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
            setUtf8Attribute(exif, ExifInterface.TAG_ARTIST, patch.newArtist)
        }

        if (patch.clearSoftware) {
            exif.setAttribute(ExifInterface.TAG_SOFTWARE, null)
        } else if (patch.newSoftware != null) {
            setUtf8Attribute(exif, ExifInterface.TAG_SOFTWARE, patch.newSoftware)
        }

        patch.rawTagRemovals.forEach { tag ->
            if (tag !in PROTECTED_TAGS) exif.setAttribute(tag, null)
        }
        patch.rawTagOverrides.forEach { (tag, value) ->
            if (tag !in PROTECTED_TAGS) {
                if (tag in UTF8_TEXT_TAGS) {
                    setUtf8Attribute(exif, tag, value)
                } else {
                    exif.setAttribute(tag, value)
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
    }

    private fun syncMediaStoreTimestamps(uri: Uri, patch: MetadataPatch) {
        val epochMs = parseExifDateToEpochMs(patch.newDateTimeOriginal, patch.newOffsetTime) ?: return
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DATE_TAKEN, epochMs)
            put(MediaStore.Images.Media.DATE_MODIFIED, epochMs / 1000L)
        }
        try {
            contentResolver.update(uri, values, null, null)
        } catch (_: Throwable) {
        }

        val filePath = queryMediaStoreDataPath(uri)
        if (!filePath.isNullOrBlank()) {
            try {
                val targetFile = File(filePath)
                if (targetFile.exists() && targetFile.canWrite()) {
                    targetFile.setLastModified(epochMs)
                }
            } catch (_: Throwable) {
            }
        }
    }

    private fun renameMediaToShootingTime(
        asset: PhotoAssetRef,
        targetUri: Uri,
        patch: MetadataPatch,
    ): Uri? {
        val effectiveExifTime = patch.newDateTimeOriginal
            ?: runCatching {
                contentResolver.openInputStream(targetUri)?.use { stream ->
                    val exif = ExifInterface(stream)
                    exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                        ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
                        ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                }
            }.getOrNull()
        val newName = ExifDateTimeUtils.buildShootingTimeFileName(effectiveExifTime, asset.fileName)
            ?: return null
        if (newName == asset.fileName) return null

        return when {
            isWritableMediaStoreUri(targetUri) -> {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, newName)
                }
                try {
                    contentResolver.update(targetUri, values, null, null)
                } catch (_: Throwable) {
                }
                null
            }
            isDirectSafDocumentUri(context, targetUri) -> {
                try {
                    DocumentsContract.renameDocument(contentResolver, targetUri, newName)
                } catch (_: Throwable) {
                    null
                }
            }
            else -> null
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
            val value = if (tag in UTF8_TEXT_TAGS) {
                readUtf8Attribute(exif, tag)
            } else {
                exif.getAttribute(tag)
            } ?: return@forEach
            tags += RawMetadataTag(
                group = group,
                key = tag,
                displayValue = value,
                rawValue = value,
                isWritable = canWrite && tag !in PROTECTED_TAGS,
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

        tags += RawMetadataTag(
            group = "File/Asset",
            key = "File:Name",
            displayValue = asset.fileName,
            rawValue = asset.fileName,
            isWritable = false,
        )
        tags += RawMetadataTag(
            group = "File/Asset",
            key = "File:MimeType",
            displayValue = asset.mimeType,
            rawValue = asset.mimeType,
            isWritable = false,
        )
        structured.fileSizeBytes?.let { size ->
            tags += RawMetadataTag(
                group = "File/Asset",
                key = "File:SizeBytes",
                displayValue = size.toString(),
                rawValue = size.toString(),
                isWritable = false,
            )
        }
        structured.assetCreationEpochMs?.let { taken ->
            tags += RawMetadataTag(
                group = "File/Asset",
                key = "Asset:DateTakenEpochMs",
                displayValue = taken.toString(),
                rawValue = taken.toString(),
                isWritable = false,
            )
        }
        structured.fileModifiedEpochMs?.let { modified ->
            tags += RawMetadataTag(
                group = "File/Asset",
                key = "Asset:DateModifiedEpochMs",
                displayValue = modified.toString(),
                rawValue = modified.toString(),
                isWritable = false,
            )
        }
        tags += RawMetadataTag(
            group = "File/Asset",
            key = "Asset:MotionPhoto",
            displayValue = isMotionPhoto.toString(),
            rawValue = isMotionPhoto.toString(),
            isWritable = false,
        )

        return tags
    }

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

        private val UTF8_TEXT_TAGS = setOf(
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

        /**
         * androidx ExifInterface 默认用 US-ASCII 解码 STRING 类型标签，会导致中文变乱码或丢失；
         * 通过公开的 getAttributeBytes 按 UTF-8 解码可正常读取其他软件或本应用写入的中文。
         */
        internal fun decodeUtf8ExifBytes(rawBytes: ByteArray?): String? {
            if (rawBytes == null || rawBytes.isEmpty()) return null
            var end = rawBytes.size
            while (end > 0 && rawBytes[end - 1] == 0.toByte()) {
                end -= 1
            }
            if (end <= 0) return null
            val decoded = rawBytes.copyOfRange(0, end).toString(Charsets.UTF_8)
            return decoded.takeIf { !it.contains('\uFFFD') }
        }

        internal fun readUtf8Attribute(exif: ExifInterface, tag: String): String? {
            val rawBytes = try {
                exif.getAttributeBytes(tag)
            } catch (_: Throwable) {
                null
            }
            return decodeUtf8ExifBytes(rawBytes) ?: exif.getAttribute(tag)
        }

        /**
         * androidx ExifInterface.setAttribute 对 STRING 标签按 US-ASCII 编码，非 ASCII 字符会被写成 '?'；
         * 含非 ASCII 字符时替换为等价的 UTF-8 字节 ExifAttribute，兼容主流相册与 EXIF 工具。
         */
        @Suppress("UNCHECKED_CAST")
        internal fun setUtf8Attribute(exif: ExifInterface, tag: String, value: String) {
            exif.setAttribute(tag, value)
            if (value.none { it.code > 0x7F }) return
            try {
                val utf8Bytes = (value + '\u0000').toByteArray(Charsets.UTF_8)
                val attrClass = Class.forName("androidx.exifinterface.media.ExifInterface\$ExifAttribute")
                val ctor = attrClass.getDeclaredConstructor(Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, ByteArray::class.java)
                ctor.isAccessible = true
                val utf8Attr = ctor.newInstance(IFD_FORMAT_STRING, utf8Bytes.size, utf8Bytes)

                val mAttributesField = ExifInterface::class.java.getDeclaredField("mAttributes")
                mAttributesField.isAccessible = true
                val maps = mAttributesField.get(exif) as? Array<MutableMap<String, Any>> ?: return
                for (map in maps) {
                    if (map.containsKey(tag)) {
                        map[tag] = utf8Attr
                    }
                }
            } catch (_: Throwable) {
                // 反射不可用时保留默认 setAttribute 行为，避免崩溃
            }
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

        fun canAttemptInPlaceWrite(context: Context, uri: Uri): Boolean {
            return isWritableMediaStoreUri(uri) ||
                resolveDocumentMediaStoreUri(context, uri) != null ||
                isDirectSafDocumentUri(context, uri)
        }

        fun canManageMedia(context: Context): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
            return runCatching { MediaStore.canManageMedia(context) }.getOrDefault(false)
        }

        fun isRawFormat(mimeType: String, fileName: String): Boolean =
            ImageFormatCatalog.isRawFormat(mimeType, fileName)

        fun isHeicFormat(mimeType: String, fileName: String): Boolean =
            ImageFormatCatalog.isHeicFormat(mimeType, fileName)

        fun isInPlaceWritableFormat(mimeType: String, fileName: String): Boolean =
            ImageFormatCatalog.isInPlaceWritableFormat(mimeType, fileName)

        fun isSaveAsNewSupportedFormat(mimeType: String, fileName: String): Boolean {
            if (isRawFormat(mimeType, fileName) || isHeicFormat(mimeType, fileName)) return false
            return isInPlaceWritableFormat(mimeType, fileName)
        }

        private val PROTECTED_TAGS = setOf(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.TAG_COLOR_SPACE,
            ExifInterface.TAG_IMAGE_WIDTH,
            ExifInterface.TAG_IMAGE_LENGTH,
        )

        private val GPS_TAGS = listOf(
            ExifInterface.TAG_GPS_VERSION_ID,
            ExifInterface.TAG_GPS_LATITUDE,
            ExifInterface.TAG_GPS_LATITUDE_REF,
            ExifInterface.TAG_GPS_LONGITUDE,
            ExifInterface.TAG_GPS_LONGITUDE_REF,
            ExifInterface.TAG_GPS_ALTITUDE,
            ExifInterface.TAG_GPS_ALTITUDE_REF,
            ExifInterface.TAG_GPS_TIMESTAMP,
            ExifInterface.TAG_GPS_DATESTAMP,
            ExifInterface.TAG_GPS_SATELLITES,
            ExifInterface.TAG_GPS_STATUS,
            ExifInterface.TAG_GPS_MEASURE_MODE,
            ExifInterface.TAG_GPS_DOP,
            ExifInterface.TAG_GPS_SPEED_REF,
            ExifInterface.TAG_GPS_SPEED,
            ExifInterface.TAG_GPS_TRACK_REF,
            ExifInterface.TAG_GPS_TRACK,
            ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
            ExifInterface.TAG_GPS_IMG_DIRECTION,
            ExifInterface.TAG_GPS_MAP_DATUM,
            ExifInterface.TAG_GPS_DEST_LATITUDE_REF,
            ExifInterface.TAG_GPS_DEST_LATITUDE,
            ExifInterface.TAG_GPS_DEST_LONGITUDE_REF,
            ExifInterface.TAG_GPS_DEST_LONGITUDE,
            ExifInterface.TAG_GPS_PROCESSING_METHOD,
            ExifInterface.TAG_GPS_AREA_INFORMATION,
        )

        private val TIME_TAGS = listOf(
            ExifInterface.TAG_DATETIME_ORIGINAL,
            ExifInterface.TAG_DATETIME_DIGITIZED,
            ExifInterface.TAG_DATETIME,
            ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
            ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
            ExifInterface.TAG_OFFSET_TIME,
            ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
            ExifInterface.TAG_SUBSEC_TIME_DIGITIZED,
            ExifInterface.TAG_SUBSEC_TIME,
        )

        private val DEVICE_TAGS = listOf(
            ExifInterface.TAG_MAKE,
            ExifInterface.TAG_MODEL,
            ExifInterface.TAG_LENS_MAKE,
            ExifInterface.TAG_LENS_MODEL,
            ExifInterface.TAG_BODY_SERIAL_NUMBER,
            ExifInterface.TAG_LENS_SERIAL_NUMBER,
            ExifInterface.TAG_CAMERA_OWNER_NAME,
            ExifInterface.TAG_SOFTWARE,
            ExifInterface.TAG_ARTIST,
            ExifInterface.TAG_COPYRIGHT,
            ExifInterface.TAG_USER_COMMENT,
        )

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
        )
    }
}