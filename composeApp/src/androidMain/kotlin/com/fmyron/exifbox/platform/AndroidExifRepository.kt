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
import com.fmyron.exifbox.domain.SaveMode
import com.fmyron.exifbox.domain.SaveResult
import com.fmyron.exifbox.domain.StructuredMetadata
import com.fmyron.exifbox.domain.usecase.ExifDateTimeUtils
import com.fmyron.exifbox.domain.usecase.ExifTagCatalog
import com.fmyron.exifbox.domain.usecase.ImageFormatCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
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
            ?: error(appStrings().cannotOpenFileStream(asset.uriOrPath))

        val latLong = exif.latLong
        // XMP 是 UTF-8 XML，走字节解码，避免 getAttribute 的 ASCII 解码把中文打成 ??????
        val xmpString = readExifTextAttribute(exif, ExifInterface.TAG_XMP).orEmpty()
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
                if ((flashBits and 0x1) != 0) appStrings().flashFired else appStrings().flashDidNotFire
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
                    ExifInterface.WHITE_BALANCE_AUTO.toInt() -> appStrings().whiteBalanceAuto
                    ExifInterface.WHITE_BALANCE_MANUAL.toInt() -> appStrings().whiteBalanceManual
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
            val parsedUris = assets.map { Uri.parse(it.uriOrPath) }
            val writableMediaUris = parsedUris
                .mapNotNull { resolveDocumentMediaStoreUri(context, it) }
                .distinct()
            if (writableMediaUris.isNotEmpty()) {
                // 已经能写（本应用自己入库、相册已授权、或系统已记住授权）就别再弹一次授权框：
                // 先用可写文件描述符探测，只有确实写不了的才去 createWriteRequest。
                val needPrompt = writableMediaUris.filterNot { canOpenWritableDescriptor(context, it) }
                if (needPrompt.isEmpty()) return true
                val pendingIntent = MediaStore.createWriteRequest(contentResolver, needPrompt)
                return permissionHost.launchIntentSenderForResult(pendingIntent)
            }
            // SAF 文档必须真的带 FLAG_SUPPORTS_WRITE 才算可写，否则只读文档会误显示「可修改原图」
            if (parsedUris.isNotEmpty() && parsedUris.all { safDocumentSupportsWrite(context, it) }) {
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
        try {
            val sourceUri = Uri.parse(asset.uriOrPath)
            if (isRawFormat(asset.mimeType, asset.fileName)) {
                return@withContext SaveResult(
                    assetId = asset.id,
                    success = false,
                    errorCode = "RAW_READ_ONLY",
                    errorMessage = appStrings().rawReadOnlyError(asset.fileName),
                )
            }

            when (mode) {
                SaveMode.MODIFY_ORIGINAL -> {
                    if (!isInPlaceWritableFormat(asset.mimeType, asset.fileName)) {
                        return@withContext SaveResult(
                            assetId = asset.id,
                            success = false,
                            errorCode = "UNSUPPORTED_INPLACE_FORMAT",
                            errorMessage = appStrings().formatInPlaceUnsupportedError(asset.mimeType),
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
                            errorMessage = appStrings().androidHeicUnsupportedError,
                        )
                    }
                    if (!isSaveAsNewSupportedFormat(asset.mimeType, asset.fileName)) {
                        return@withContext SaveResult(
                            assetId = asset.id,
                            success = false,
                            errorCode = "UNSUPPORTED_FORMAT",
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
                isHeicFormat(asset.mimeType, asset.fileName) ->
                    appStrings().androidHeicIoError(throwable.message)
                throwable is SecurityException ->
                    appStrings().writePermissionNotGrantedError
                else ->
                    throwable.message?.takeIf { it.isNotBlank() } ?: appStrings().writeFailedDefault
            }
            SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = if (throwable is SecurityException) "PERMISSION_DENIED" else "ANDROID_WRITE_ERROR",
                errorMessage = msg,
            )
        }
    }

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

        // 只回写「这条补丁真正写过的标签」：按分组过滤仍会把快照里所有可写标签写回去，
        // 撤销一批时间修改就会顺带覆盖用户在后续批次里改的作者/软件等字段。
        // touchedRawTags 为 null（隐私清理 / 旧调用）时退回「快照全部可写标签」。
        val restorableTagValues = if (touchedRawTags == null) {
            originalWritableMap
        } else {
            originalWritableMap.filterKeys { it in touchedRawTags }
        }

        // 只删除「本次补丁可能新增」的标签：快照里没有的标签，可能是本来就不存在（该删），
        // 也可能是当时读不到（绝不能删）。按分组 + 可读性双重限制，避免撤销误删原图定位。
        val tagsToRemove = INSPECTED_TAGS
            .map { it.second }
            .filter { tag ->
                tag !in PROTECTED_TAGS && tag !in NON_ROUNDTRIP_TAGS && tag !in originalWritableMap.keys &&
                    (touchedRawTags == null || tag in touchedRawTags) &&
                    when {
                        tag in GPS_TAGS -> restoreLocation && beforeBundle.locationReadable
                        tag in TIME_TAGS -> restoreTime
                        else -> restoreTags
                    }
            }

        val knownLat = beforeBundle.structured.latitudeWgs84
        val knownLon = beforeBundle.structured.longitudeWgs84

        val restorePatch = MetadataPatch(
            newDateTimeOriginal = if (restoreTime) beforeBundle.structured.dateTimeOriginal else null,
            syncAllTimeFields = false,
            // 仅当确认「原本确实没有定位」时才清空；读不到定位时保持现状
            clearLocation = restoreLocation && knownLat == null && beforeBundle.locationReadable,
            newLatitudeWgs84 = if (restoreLocation) knownLat else null,
            newLongitudeWgs84 = if (restoreLocation) knownLon else null,
            rawTagOverrides = restorableTagValues,
            rawTagRemovals = tagsToRemove,
        )
        val result = applyMetadataPatch(asset, restorePatch, SaveMode.MODIFY_ORIGINAL)
        if (restoreLocation && !beforeBundle.locationReadable) {
            result.copy(
                warningMessage = result.warningMessage
                    ?: appStrings().restoreLocationUnavailableWarning,
            )
        } else {
            result
        }
    }

    private suspend fun modifyOriginalInPlace(
        asset: PhotoAssetRef,
        uri: Uri,
        patch: MetadataPatch,
    ): SaveResult {
        val targetUri = resolveDocumentMediaStoreUri(context, uri) ?: uri
        val canWriteTarget = isWritableMediaStoreUri(targetUri) || safDocumentSupportsWrite(context, targetUri)
        if (!canWriteTarget) {
            return SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = "READ_ONLY_URI",
                errorMessage = appStrings().readOnlyUriError,
            )
        }
        if (asset.isLiveOrMotionPhoto && patch.clearsAllMetadata()) {
            return SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = "MOTION_PHOTO_PROTECTED",
                errorMessage = appStrings().motionPhotoInPlaceAllClearError,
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
                                errorMessage = appStrings().writePermissionNotGrantedError,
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
                                errorMessage = appStrings().writePermissionNotGrantedError,
                            )
                        }
                        writeAttributesToUri(targetUri, patch)
                    }
                    else -> throw securityEx
                }
            }

            if (isWritableMediaStoreUri(targetUri)) {
                // 应用不写时区：统计 DATE_TAKEN 时沿用照片自带的 OffsetTime（缺失则按设备时区）
                syncMediaStoreTimestamps(targetUri, patch, readOffsetTimeOriginal(targetUri))
            }
        }

        val renameOutcome = if (patch.renameToShootingTime) {
            renameMediaToShootingTime(asset, targetUri, patch)
        } else {
            RenameOutcome()
        }
        return SaveResult(
            assetId = asset.id,
            success = true,
            newAssetId = renameOutcome.newUri?.takeIf { it.toString() != asset.uriOrPath }?.toString(),
            warningMessage = renameOutcome.warning,
        )
    }

    private fun writeAttributesToUri(uri: Uri, patch: MetadataPatch) {
        contentResolver.openFileDescriptor(uri, "rw")?.use { pfd ->
            val exif = ExifInterface(pfd.fileDescriptor)
            applyPatchToExif(exif, patch)
            exif.saveAttributes()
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

            // 2. 在临时文件上修改元数据
            val exif = ExifInterface(tempFile)
            applyPatchToExif(exif, patch)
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
            if (tag !in PROTECTED_TAGS && tag !in READ_ONLY_TAGS) exif.setAttribute(tag, null)
        }
        patch.rawTagOverrides.forEach { (tag, value) ->
            if (tag !in PROTECTED_TAGS && tag !in READ_ONLY_TAGS) {
                when {
                    tag == ExifInterface.TAG_XMP -> setUtf8XmpAttribute(exif, value)
                    tag in TEXT_TAGS -> setUtf8Attribute(exif, tag, value)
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
    }

    private fun syncMediaStoreTimestamps(uri: Uri, patch: MetadataPatch, offsetTime: String?) {
        val epochMs = parseExifDateToEpochMs(patch.newDateTimeOriginal, offsetTime) ?: return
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
                    exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                        ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
                        ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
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

        @Suppress("UNCHECKED_CAST")
        internal fun setUtf8Attribute(exif: ExifInterface, tag: String, value: String) {
            exif.setAttribute(tag, value)
            if (value.none { it.code > 0x7F }) return
            try {
                val ctor = exifAttributeCtor ?: return
                val field = exifAttributesField ?: return
                val utf8Bytes = (value + '\u0000').toByteArray(Charsets.UTF_8)
                val utf8Attr = ctor.newInstance(IFD_FORMAT_STRING, utf8Bytes.size, utf8Bytes)
                val maps = field.get(exif) as? Array<MutableMap<String, Any>> ?: return
                for (map in maps) {
                    if (map.containsKey(tag)) {
                        map[tag] = utf8Attr
                    }
                }
            } catch (_: Throwable) {
                // 反射不可用时保留默认 setAttribute 行为，避免崩溃
            }
        }

        @Suppress("UNCHECKED_CAST")
        internal fun setUtf8XmpAttribute(exif: ExifInterface, value: String) {
            exif.setAttribute(ExifInterface.TAG_XMP, value)
            if (value.none { it.code > 0x7F }) return
            try {
                val ctor = exifAttributeCtor ?: return
                val utf8Bytes = value.toByteArray(Charsets.UTF_8)
                val utf8Attr = ctor.newInstance(IFD_FORMAT_BYTE, utf8Bytes.size, utf8Bytes)
                exifSeparateXmpField?.let { sepField ->
                    if (sepField.get(exif) != null) {
                        sepField.set(exif, utf8Attr)
                    }
                }
                val maps = exifAttributesField?.get(exif) as? Array<MutableMap<String, Any>> ?: return
                for (map in maps) {
                    if (map.containsKey(ExifInterface.TAG_XMP)) {
                        map[ExifInterface.TAG_XMP] = utf8Attr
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
        )
    }
}