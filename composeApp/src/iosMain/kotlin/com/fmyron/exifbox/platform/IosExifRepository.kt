@file:OptIn(ExperimentalForeignApi::class)

package com.fmyron.exifbox.platform

import com.fmyron.exifbox.i18n.appStrings

import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.PlatformExifRepository
import com.fmyron.exifbox.domain.RawMetadataTag
import com.fmyron.exifbox.domain.SaveMode
import com.fmyron.exifbox.domain.SaveResult
import com.fmyron.exifbox.domain.StructuredMetadata
import com.fmyron.exifbox.domain.usecase.ExifDateTimeUtils
import com.fmyron.exifbox.domain.usecase.ExifTagCatalog
import com.fmyron.exifbox.domain.usecase.ImageFormatCatalog
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.useContents
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFBooleanRef
import platform.CoreFoundation.CFDataCreateMutable
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFErrorRefVar
import platform.CoreFoundation.CFMutableDataRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.kCFBooleanFalse
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreLocation.CLLocation
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDictionary
import platform.Foundation.NSLocale
import platform.Foundation.NSNumber
import platform.Foundation.NSTimeZone
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970
import platform.Foundation.timeZoneForSecondsFromGMT
import platform.ImageIO.CGImageDestinationCopyImageSource
import platform.ImageIO.CGImageDestinationCreateWithData
import platform.ImageIO.CGImageMetadataCopyTagWithPath
import platform.ImageIO.CGImageMetadataCreateMutable
import platform.ImageIO.CGImageMetadataCreateMutableCopy
import platform.ImageIO.CGImageMetadataRemoveTagWithPath
import platform.ImageIO.CGImageMetadataSetTagWithPath
import platform.ImageIO.CGImageMetadataSetValueWithPath
import platform.ImageIO.CGImageSourceCopyMetadataAtIndex
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.CGImageSourceGetType
import platform.ImageIO.CGMutableImageMetadataRef
import platform.ImageIO.kCGImageDestinationMergeMetadata
import platform.ImageIO.kCGImageDestinationMetadata
import platform.ImageIO.kCGImagePropertyExifDateTimeDigitized
import platform.ImageIO.kCGImagePropertyExifDateTimeOriginal
import platform.ImageIO.kCGImagePropertyExifDictionary
import platform.ImageIO.kCGImagePropertyExifExposureTime
import platform.ImageIO.kCGImagePropertyExifFNumber
import platform.ImageIO.kCGImagePropertyExifFlash
import platform.ImageIO.kCGImagePropertyExifFocalLength
import platform.ImageIO.kCGImagePropertyExifISOSpeedRatings
import platform.ImageIO.kCGImagePropertyExifLensModel
import platform.ImageIO.kCGImagePropertyExifOffsetTimeOriginal
import platform.ImageIO.kCGImagePropertyGPSDictionary
import platform.ImageIO.kCGImagePropertyGPSLatitude
import platform.ImageIO.kCGImagePropertyGPSLatitudeRef
import platform.ImageIO.kCGImagePropertyGPSLongitude
import platform.ImageIO.kCGImagePropertyGPSLongitudeRef
import platform.ImageIO.kCGImagePropertyOrientation
import platform.ImageIO.kCGImagePropertyPixelHeight
import platform.ImageIO.kCGImagePropertyPixelWidth
import platform.ImageIO.kCGImagePropertyTIFFDateTime
import platform.ImageIO.kCGImagePropertyTIFFDictionary
import platform.ImageIO.kCGImagePropertyTIFFMake
import platform.ImageIO.kCGImagePropertyTIFFModel
import platform.Photos.PHAccessLevelReadWrite
import platform.Photos.PHAsset
import platform.Photos.PHAssetChangeRequest
import platform.Photos.PHAssetCreationRequest
import platform.Photos.PHAssetMediaSubtypePhotoLive
import platform.Photos.PHAssetResourceTypePhoto
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHImageManager
import platform.Photos.PHImageRequestOptions
import platform.Photos.PHImageRequestOptionsDeliveryModeHighQualityFormat
import platform.Photos.PHImageRequestOptionsVersionOriginal
import platform.Photos.PHPhotoLibrary
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt

class IosExifRepository : PlatformExifRepository {

    override val supportsInPlaceExifEdit: Boolean = false

    override suspend fun readMetadata(
        asset: PhotoAssetRef,
        onCloudDownloadProgress: ((Float) -> Unit)?,
    ): PhotoMetadataBundle = withContext(Dispatchers.IO) {
        val phAsset = fetchPhAsset(asset.id)
        val imageData = if (phAsset != null) {
            requestOriginalImageData(phAsset, onCloudDownloadProgress)
        } else {
            NSData.dataWithContentsOfFile(asset.uriOrPath)
        } ?: error(appStrings().iosCannotReadImageDataError)

        val properties = readImageProperties(imageData)
        val exifDict = properties[kCGImagePropertyExifDictionary.toKotlinString()] as? NSDictionary
        val tiffDict = properties[kCGImagePropertyTIFFDictionary.toKotlinString()] as? NSDictionary
        val gpsDict = properties[kCGImagePropertyGPSDictionary.toKotlinString()] as? NSDictionary

        val (lat, lon) = parseGps(gpsDict) ?: phAsset?.location?.let {
            it.coordinate.useContents { latitude to longitude }
        } ?: (null to null)

        val isLivePhoto = phAsset != null &&
            (phAsset.mediaSubtypes and PHAssetMediaSubtypePhotoLive) != 0uL

        val isRaw = isRawFormat(asset.mimeType, asset.fileName)

        val isoList = exifDict?.objectForKey(kCGImagePropertyExifISOSpeedRatings.toKotlinString()) as? List<*>
        val isoValue = (isoList?.firstOrNull() as? NSNumber)?.intValue

        val focalLengthStr = (exifDict?.objectForKey(kCGImagePropertyExifFocalLength.toKotlinString()) as? NSNumber)
            ?.doubleValue
            ?.takeIf { it > 0.0 }
            ?.let { mm -> "${(mm * 10.0).roundToInt() / 10.0}mm" }

        val flashStr = (exifDict?.objectForKey(kCGImagePropertyExifFlash.toKotlinString()) as? NSNumber)
            ?.intValue
            ?.let { bits -> if ((bits and 0x1) != 0) appStrings().flashFired else appStrings().flashDidNotFire }

        val exposureBiasStr = (exifDict?.objectForKey("ExposureBiasValue") as? NSNumber)
            ?.doubleValue
            ?.let { ev ->
                val rounded = (ev * 10.0).roundToInt() / 10.0
                val numStr = if (rounded % 1.0 == 0.0) rounded.toInt().toString() else rounded.toString()
                when {
                    rounded > 0.0 -> "+$numStr EV"
                    rounded < 0.0 -> "$numStr EV"
                    else -> "0 EV"
                }
            }

        val whiteBalanceStr = (exifDict?.objectForKey("WhiteBalance") as? NSNumber)
            ?.intValue
            ?.let { wb ->
                when (wb) {
                    0 -> appStrings().whiteBalanceAuto
                    1 -> appStrings().whiteBalanceManual
                    else -> null
                }
            }

        val creationEpochMs = phAsset?.creationDate?.timeIntervalSince1970?.times(1000.0)?.toLong()
        val modifiedEpochMs = phAsset?.modificationDate?.timeIntervalSince1970?.times(1000.0)?.toLong()

        val structured = StructuredMetadata(
            dateTimeOriginal = exifDict?.objectForKey(kCGImagePropertyExifDateTimeOriginal.toKotlinString()) as? String,
            createDate = exifDict?.objectForKey(kCGImagePropertyExifDateTimeDigitized.toKotlinString()) as? String,
            modifyDate = tiffDict?.objectForKey(kCGImagePropertyTIFFDateTime.toKotlinString()) as? String,
            offsetTimeOriginal = exifDict?.objectForKey(kCGImagePropertyExifOffsetTimeOriginal.toKotlinString()) as? String,
            assetCreationEpochMs = creationEpochMs,
            fileModifiedEpochMs = modifiedEpochMs,
            latitudeWgs84 = lat,
            longitudeWgs84 = lon,
            make = tiffDict?.objectForKey(kCGImagePropertyTIFFMake.toKotlinString()) as? String,
            model = tiffDict?.objectForKey(kCGImagePropertyTIFFModel.toKotlinString()) as? String,
            lensModel = exifDict?.objectForKey(kCGImagePropertyExifLensModel.toKotlinString()) as? String,
            focalLength = focalLengthStr,
            exposureTime = (exifDict?.objectForKey(kCGImagePropertyExifExposureTime.toKotlinString()) as? NSNumber)?.stringValue,
            fNumber = (exifDict?.objectForKey(kCGImagePropertyExifFNumber.toKotlinString()) as? NSNumber)?.stringValue,
            iso = isoValue,
            exposureBias = exposureBiasStr,
            whiteBalance = whiteBalanceStr,
            flash = flashStr,
            width = (properties[kCGImagePropertyPixelWidth.toKotlinString()] as? NSNumber)?.intValue,
            height = (properties[kCGImagePropertyPixelHeight.toKotlinString()] as? NSNumber)?.intValue,
            fileSizeBytes = imageData.length.toLong(),
            orientation = (properties[kCGImagePropertyOrientation.toKotlinString()] as? NSNumber)?.intValue,
            artist = (tiffDict?.objectForKey("Artist") as? String)?.takeIf { it.isNotBlank() },
            software = (tiffDict?.objectForKey("Software") as? String)?.takeIf { it.isNotBlank() },
        )

        val resolvedAsset = asset.copy(
            canModifyOriginal = phAsset != null && !isRaw,
            isLiveOrMotionPhoto = isLivePhoto,
        )

        val rawTags = flattenPropertiesToRawTags(
            asset = resolvedAsset,
            structured = structured,
            exifDict = exifDict,
            tiffDict = tiffDict,
            gpsDict = gpsDict,
            canWrite = !isRaw,
        )

        PhotoMetadataBundle(
            asset = resolvedAsset,
            structured = structured,
            rawTags = rawTags,
        )
    }

    override suspend fun requestWritePermission(assets: List<PhotoAssetRef>): Boolean {
        return suspendCancellableCoroutine { cont ->
            PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelReadWrite) { status ->
                val granted = status == PHAuthorizationStatusAuthorized || status == PHAuthorizationStatusLimited
                if (cont.isActive) cont.resume(granted)
            }
        }
    }

    override suspend fun applyMetadataPatch(
        asset: PhotoAssetRef,
        patch: MetadataPatch,
        mode: SaveMode,
    ): SaveResult = withContext(Dispatchers.IO) {
        if (isRawFormat(asset.mimeType, asset.fileName)) {
            return@withContext SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = "RAW_READ_ONLY",
                errorMessage = appStrings().rawReadOnlyError(asset.fileName),
            )
        }

        val phAsset = runCatching { fetchPhAsset(asset.id) }.getOrNull()

        // 1. 最优快速路径：修改原图且仅改动时间/定位 -> 直接走 PhotoKit 原地更新，100% 保留 Live Photo 与 iCloud。
        // 与 Android 端对齐：任何异常都转为 SaveResult，不冒泡进 UI。
        if (mode == SaveMode.MODIFY_ORIGINAL && patch.isTimeOrLocationOnly()) {
            if (phAsset == null) {
                return@withContext SaveResult(
                    assetId = asset.id,
                    success = false,
                    errorCode = "READ_ONLY_SHARE_SOURCE",
                    errorMessage = appStrings().iosSharedNoAssetError,
                )
            }
            return@withContext try {
                updateAssetTimeAndLocationInPlace(asset.id, phAsset, patch, overrideCreationDate = null)
            } catch (ce: CancellationException) {
                throw ce
            } catch (throwable: Throwable) {
                SaveResult(
                    assetId = asset.id,
                    success = false,
                    errorCode = "IOS_WRITE_ERROR",
                    errorMessage = throwable.message ?: appStrings().iosInPlaceWriteFailedError,
                )
            }
        }

        // 2. iOS 限制说明：修改任意 EXIF 字段或执行隐私清理时，PhotoKit 不允许直接篡改原字节流
        if (mode == SaveMode.MODIFY_ORIGINAL) {
            return@withContext SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = "IOS_EXIF_INPLACE_UNSUPPORTED",
                errorMessage = appStrings().inPlaceIosLimitedReason,
            )
        }

        // 3. 存为新图：使用 CGImageDestinationCopyImageSource 零重编码拷贝图像流并替换元数据
        try {
            val sourceData = if (phAsset != null) {
                requestOriginalImageData(phAsset, null)
            } else {
                NSData.dataWithContentsOfFile(asset.uriOrPath)
            } ?: error(appStrings().cannotReadOriginalBytesError)

            val outputData = rewriteMetadataLosslessly(sourceData, patch)
            val isTimeCleared = patch.clearsTimeMetadata() && patch.newDateTimeOriginal == null
            val newCreationDate = when {
                patch.newDateTimeOriginal != null ->
                    parseExifDateToNsDate(patch.newDateTimeOriginal, null)
                isTimeCleared -> null
                else -> phAsset?.creationDate
            }
            val newLocation = when {
                patch.clearLocation || patch.clearsLocationMetadata() -> null
                patch.newLatitudeWgs84 != null && patch.newLongitudeWgs84 != null ->
                    CLLocation(latitude = patch.newLatitudeWgs84, longitude = patch.newLongitudeWgs84)
                else -> phAsset?.location
            }

            val (newLocalId, errorMessage) = createPhotoAssetFromData(outputData, newCreationDate, newLocation)
            if (newLocalId == null) {
                error(errorMessage ?: appStrings().iosPhotoKitSaveFailedError)
            }
            SaveResult(
                assetId = asset.id,
                success = true,
                newAssetId = newLocalId,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (throwable: Throwable) {
            SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = "IOS_WRITE_ERROR",
                errorMessage = throwable.message ?: appStrings().iosSaveNewFailedError,
            )
        }
    }

    override suspend fun restoreSnapshot(
        asset: PhotoAssetRef,
        beforeBundle: PhotoMetadataBundle,
    ): SaveResult {
        val phAsset = fetchPhAsset(asset.id)
            ?: return SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = "ASSET_MISSING",
                errorMessage = appStrings().iosAssetNotFoundError,
            )

        val restorePatch = MetadataPatch(
            newDateTimeOriginal = beforeBundle.structured.dateTimeOriginal,
            clearLocation = beforeBundle.structured.latitudeWgs84 == null || beforeBundle.structured.longitudeWgs84 == null,
            newLatitudeWgs84 = beforeBundle.structured.latitudeWgs84,
            newLongitudeWgs84 = beforeBundle.structured.longitudeWgs84,
        )
        val fallbackEpochDate = if (beforeBundle.structured.dateTimeOriginal == null) {
            beforeBundle.structured.assetCreationEpochMs?.let { NSDate.dateWithTimeIntervalSince1970(it / 1000.0) }
        } else {
            null
        }
        return updateAssetTimeAndLocationInPlace(
            assetId = asset.id,
            phAsset = phAsset,
            patch = restorePatch,
            overrideCreationDate = fallbackEpochDate,
        )
    }

    private suspend fun updateAssetTimeAndLocationInPlace(
        assetId: String,
        phAsset: PHAsset,
        patch: MetadataPatch,
        overrideCreationDate: NSDate?,
    ): SaveResult = suspendCancellableCoroutine { cont ->
        val parsedDate = parseExifDateToNsDate(patch.newDateTimeOriginal, null)
            ?: overrideCreationDate
        PHPhotoLibrary.sharedPhotoLibrary().performChanges(
            changeBlock = {
                val request = PHAssetChangeRequest.changeRequestForAsset(phAsset)
                if (parsedDate != null) {
                    request.creationDate = parsedDate
                }
                if (patch.clearLocation) {
                    request.location = null
                } else if (patch.newLatitudeWgs84 != null && patch.newLongitudeWgs84 != null) {
                    request.location = CLLocation(
                        latitude = patch.newLatitudeWgs84,
                        longitude = patch.newLongitudeWgs84,
                    )
                }
            },
            completionHandler = { success, error ->
                if (cont.isActive) {
                    cont.resume(
                        SaveResult(
                            assetId = assetId,
                            success = success,
                            errorCode = if (success) null else "PHOTOKIT_CHANGE_FAILED",
                            errorMessage = error?.localizedDescription,
                        ),
                    )
                }
            },
        )
    }

    /**
     * 使用 ImageIO 的 CGImageDestinationCopyImageSource 进行无损容器级元数据改写。
     * 不触发像素重编码，自动保留 Display P3 ICC Profile 与 HDR Auxiliary Data；
     * 即使执行 ALL_METADATA 清理，也会强制显式保留图片方向（tiff:Orientation）。
     */
    private fun rewriteMetadataLosslessly(sourceData: NSData, patch: MetadataPatch): NSData = memScoped {
        val cfSourceData: CFDataRef = (CFBridgingRetain(sourceData) ?: error(appStrings().iosBridgeNsDataError)).reinterpret()
        val imageSource = CGImageSourceCreateWithData(cfSourceData, null) ?: run {
            CFRelease(cfSourceData)
            error(appStrings().iosImageSourceInitError)
        }

        try {
            val uti = CGImageSourceGetType(imageSource) ?: error(appStrings().iosUnknownUtiError)
            val existingMetadata = CGImageSourceCopyMetadataAtIndex(imageSource, 0u, null)
            // 全清前备份保护清单（与写保护判断用同一个 PROTECTED_IOS_KEYS，避免两份清单漂移）
            val savedProtectedTags = existingMetadata?.let { existing ->
                PROTECTED_IOS_KEYS.mapNotNull { path ->
                    val tag = withCFString(path) { cfPath ->
                        CGImageMetadataCopyTagWithPath(existing, null, cfPath)
                    }
                    if (tag != null) path to tag else null
                }
            }.orEmpty()

            val isFullWipe = patch.clearsAllMetadata()
            val mutableMetadata = when {
                isFullWipe -> CGImageMetadataCreateMutable()
                existingMetadata != null -> CGImageMetadataCreateMutableCopy(existingMetadata)
                else -> CGImageMetadataCreateMutable()
            } ?: error(appStrings().iosCreateMetadataError)

            try {
                if (isFullWipe) {
                    savedProtectedTags.forEach { (path, tag) ->
                        withCFString(path) { cfPath ->
                            CGImageMetadataSetTagWithPath(mutableMetadata, null, cfPath, tag)
                        }
                    }
                    if (savedProtectedTags.none { it.first == "tiff:Orientation" }) {
                        val orientationNum =
                            (readImageProperties(sourceData)[kCGImagePropertyOrientation.toKotlinString()] as? NSNumber)
                                ?.intValue
                        if (orientationNum != null) {
                            setMetadataString(mutableMetadata, "tiff:Orientation", orientationNum.toString())
                        }
                    }
                } else {
                    if (patch.clearsLocationMetadata()) removeGpsMetadataPaths(mutableMetadata)
                    if (patch.clearsTimeMetadata()) removeTimeMetadataPaths(mutableMetadata)
                    if (patch.clearsDeviceMetadata()) removeDeviceMetadataPaths(mutableMetadata)
                }

                patch.newDateTimeOriginal?.let { exifDate ->
                    setMetadataString(mutableMetadata, "exif:DateTimeOriginal", exifDate)
                    if (patch.syncAllTimeFields) {
                        setMetadataString(mutableMetadata, "exif:DateTimeDigitized", exifDate)
                        setMetadataString(mutableMetadata, "tiff:DateTime", exifDate)
                    }
                }

                if (patch.clearLocation) {
                    removeGpsMetadataPaths(mutableMetadata)
                } else if (patch.newLatitudeWgs84 != null && patch.newLongitudeWgs84 != null) {
                    val latRef = if (patch.newLatitudeWgs84 >= 0.0) "N" else "S"
                    val lonRef = if (patch.newLongitudeWgs84 >= 0.0) "E" else "W"
                    val latCoord = formatXmpGpsCoord(patch.newLatitudeWgs84, "N", "S")
                    val lonCoord = formatXmpGpsCoord(patch.newLongitudeWgs84, "E", "W")
                    setMetadataString(mutableMetadata, "exif:GPSLatitude", latCoord)
                    setMetadataString(mutableMetadata, "exif:GPSLatitudeRef", latRef)
                    setMetadataString(mutableMetadata, "exif:GPSLongitude", lonCoord)
                    setMetadataString(mutableMetadata, "exif:GPSLongitudeRef", lonRef)
                }

                if (patch.clearArtist) {
                    removeMetadataPath(mutableMetadata, "tiff:Artist")
                } else if (patch.newArtist != null) {
                    setMetadataString(mutableMetadata, "tiff:Artist", patch.newArtist)
                }

                if (patch.clearSoftware) {
                    removeMetadataPath(mutableMetadata, "tiff:Software")
                } else if (patch.newSoftware != null) {
                    setMetadataString(mutableMetadata, "tiff:Software", patch.newSoftware)
                }

                patch.rawTagRemovals.forEach { path ->
                    if (path !in PROTECTED_IOS_KEYS && path !in READ_ONLY_IOS_KEYS) {
                        removeMetadataPath(mutableMetadata, path)
                    }
                }
                patch.rawTagOverrides.forEach { (path, value) ->
                    if (path !in PROTECTED_IOS_KEYS && path !in READ_ONLY_IOS_KEYS) {
                        setMetadataString(mutableMetadata, path, value)
                    }
                }

                val cfOutputData: CFMutableDataRef = CFDataCreateMutable(kCFAllocatorDefault, 0)
                    ?: error(appStrings().iosCreateOutputBufferError)
                try {
                    val destination = CGImageDestinationCreateWithData(cfOutputData, uti, 1u, null)
                        ?: error(appStrings().iosDestinationInitError)
                    try {
                        val cfOptions = CFDictionaryCreateMutable(
                            kCFAllocatorDefault,
                            2,
                            kCFTypeDictionaryKeyCallBacks.ptr,
                            kCFTypeDictionaryValueCallBacks.ptr,
                        ) ?: error(appStrings().iosCreateOptionsError)
                        try {
                            CFDictionarySetValue(cfOptions, kCGImageDestinationMetadata, mutableMetadata)
                            val mergeFlag: CFBooleanRef? = if (isFullWipe) kCFBooleanFalse else kCFBooleanTrue
                            CFDictionarySetValue(cfOptions, kCGImageDestinationMergeMetadata, mergeFlag)

                            val errorPtr = alloc<CFErrorRefVar>()
                            val copied = CGImageDestinationCopyImageSource(
                                destination,
                                imageSource,
                                cfOptions,
                                errorPtr.ptr,
                            )
                            if (!copied) {
                                error(appStrings().iosLosslessWriteFailedError)
                            }
                        } finally {
                            CFRelease(cfOptions)
                        }
                    } finally {
                        CFRelease(destination)
                    }

                    CFRetain(cfOutputData)
                    return CFBridgingRelease(cfOutputData) as NSData
                } finally {
                    CFRelease(cfOutputData)
                }
            } finally {
                CFRelease(mutableMetadata)
                savedProtectedTags.forEach { (_, tag) -> CFRelease(tag) }
                if (existingMetadata != null) CFRelease(existingMetadata)
            }
        } finally {
            CFRelease(imageSource)
            CFRelease(cfSourceData)
        }
    }

    private suspend fun createPhotoAssetFromData(
        data: NSData,
        creationDate: NSDate?,
        location: CLLocation?,
    ): Pair<String?, String?> = suspendCancellableCoroutine { cont ->
        var createdLocalId: String? = null
        PHPhotoLibrary.sharedPhotoLibrary().performChanges(
            changeBlock = {
                val request = PHAssetCreationRequest.creationRequestForAsset()
                request.addResourceWithType(PHAssetResourceTypePhoto, data = data, options = null)
                if (creationDate != null) request.creationDate = creationDate
                if (location != null) request.location = location
                createdLocalId = request.placeholderForCreatedAsset?.localIdentifier
            },
            completionHandler = { success, error ->
                if (cont.isActive) {
                    if (success && createdLocalId != null) {
                        cont.resume(createdLocalId to null)
                    } else {
                        cont.resume(null to (error?.localizedDescription ?: appStrings().iosPhotoKitSaveFailedError))
                    }
                }
            },
        )
    }

    private suspend fun requestOriginalImageData(
        phAsset: PHAsset,
        onCloudDownloadProgress: ((Float) -> Unit)?,
    ): NSData? = suspendCancellableCoroutine { cont ->
        val options = PHImageRequestOptions().apply {
            networkAccessAllowed = true
            deliveryMode = PHImageRequestOptionsDeliveryModeHighQualityFormat
            version = PHImageRequestOptionsVersionOriginal
            progressHandler = { progress, _, _, _ ->
                onCloudDownloadProgress?.invoke(progress.toFloat())
            }
        }
        val requestId = PHImageManager.defaultManager().requestImageDataAndOrientationForAsset(
            asset = phAsset,
            options = options,
        ) { data, _, _, _ ->
            if (cont.isActive) cont.resume(data)
        }
        cont.invokeOnCancellation {
            PHImageManager.defaultManager().cancelImageRequest(requestId)
        }
    }

    private fun fetchPhAsset(localIdentifier: String): PHAsset? {
        val result = PHAsset.fetchAssetsWithLocalIdentifiers(listOf(localIdentifier), null)
        return result.firstObject as? PHAsset
    }

    private fun readImageProperties(data: NSData): Map<Any?, Any?> {
        val cfData: CFDataRef = (CFBridgingRetain(data) ?: return emptyMap()).reinterpret()
        val source = CGImageSourceCreateWithData(cfData, null) ?: run {
            CFRelease(cfData)
            return emptyMap()
        }
        return try {
            val cfProps = CGImageSourceCopyPropertiesAtIndex(source, 0u, null) ?: return emptyMap()
            val nsDict = CFBridgingRelease(cfProps) as? NSDictionary ?: return emptyMap()
            buildMap {
                val keys = nsDict.allKeys
                for (key in keys) {
                    put(key, nsDict.objectForKey(key))
                }
            }
        } finally {
            CFRelease(source)
            CFRelease(cfData)
        }
    }

    private fun parseGps(gpsDict: NSDictionary?): Pair<Double, Double>? {
        if (gpsDict == null) return null
        val lat = (gpsDict.objectForKey(kCGImagePropertyGPSLatitude.toKotlinString()) as? NSNumber)?.doubleValue
            ?: return null
        val lon = (gpsDict.objectForKey(kCGImagePropertyGPSLongitude.toKotlinString()) as? NSNumber)?.doubleValue
            ?: return null
        val latRef = gpsDict.objectForKey(kCGImagePropertyGPSLatitudeRef.toKotlinString()) as? String
        val lonRef = gpsDict.objectForKey(kCGImagePropertyGPSLongitudeRef.toKotlinString()) as? String
        val signedLat = if (latRef == "S") -abs(lat) else abs(lat)
        val signedLon = if (lonRef == "W") -abs(lon) else abs(lon)
        return signedLat to signedLon
    }

    /** ImageIO EXIF 字典中归属 XMP exifEX 命名空间的 CIPA 扩展字段，与 removeDeviceMetadataPaths 的移除路径对齐。 */
    private val exifExKeys = setOf(
        "LensMake",
        "LensModel",
        "BodySerialNumber",
        "LensSerialNumber",
        "CameraOwnerName",
    )

    private fun flattenPropertiesToRawTags(
        asset: PhotoAssetRef,
        structured: StructuredMetadata,
        exifDict: NSDictionary?,
        tiffDict: NSDictionary?,
        gpsDict: NSDictionary?,
        canWrite: Boolean,
    ): List<RawMetadataTag> {
        val list = mutableListOf<RawMetadataTag>()
        fun appendDict(group: String, prefix: String, dict: NSDictionary?, transformKey: (String) -> String = { "$prefix:$it" }) {
            if (dict == null) return
            for (key in dict.allKeys) {
                val k = key.toString()
                val v = dict.objectForKey(key)?.toString() ?: continue
                val fullKey = transformKey(k)
                list += RawMetadataTag(
                    group = group,
                    key = fullKey,
                    displayValue = v,
                    rawValue = v,
                    isWritable = canWrite && fullKey !in PROTECTED_IOS_KEYS && fullKey !in READ_ONLY_IOS_KEYS,
                )
            }
        }
        appendDict("EXIF", "exif", exifDict) { k ->
            if (k in exifExKeys) "exifEX:$k" else "exif:$k"
        }
        appendDict("TIFF", "tiff", tiffDict)
        appendDict("GPS", "exif", gpsDict) { k -> if (k.startsWith("GPS")) "exif:$k" else "exif:GPS$k" }

        list += RawMetadataTag(
            group = "File/Asset",
            key = "File:Name",
            displayValue = asset.fileName,
            rawValue = asset.fileName,
            isWritable = false,
        )
        list += RawMetadataTag(
            group = "File/Asset",
            key = "File:MimeType",
            displayValue = asset.mimeType,
            rawValue = asset.mimeType,
            isWritable = false,
        )
        structured.fileSizeBytes?.let { size ->
            list += RawMetadataTag(
                group = "File/Asset",
                key = "File:SizeBytes",
                displayValue = size.toString(),
                rawValue = size.toString(),
                isWritable = false,
            )
        }
        structured.assetCreationEpochMs?.let { epoch ->
            list += RawMetadataTag(
                group = "File/Asset",
                key = "Asset:CreationEpochMs",
                displayValue = epoch.toString(),
                rawValue = epoch.toString(),
                isWritable = false,
            )
        }
        list += RawMetadataTag(
            group = "File/Asset",
            key = "Asset:LivePhoto",
            displayValue = asset.isLiveOrMotionPhoto.toString(),
            rawValue = asset.isLiveOrMotionPhoto.toString(),
            isWritable = false,
        )

        return list
    }

    private fun setMetadataString(
        metadata: CGMutableImageMetadataRef,
        path: String,
        value: String,
    ) {
        withCFString(path) { cfPath ->
            withCFString(value) { cfValue ->
                CGImageMetadataSetValueWithPath(metadata, null, cfPath, cfValue)
            }
        }
    }

    private fun removeMetadataPath(
        metadata: CGMutableImageMetadataRef,
        path: String,
    ) {
        withCFString(path) { cfPath ->
            CGImageMetadataRemoveTagWithPath(metadata, null, cfPath)
        }
    }

    private fun removeGpsMetadataPaths(metadata: CGMutableImageMetadataRef) {
        // 全集来自 commonMain ExifTagCatalog；iOS 的 GPS 元数据路径统一挂在 exif: 命名空间下
        ExifTagCatalog.GPS_TAG_NAMES.map { "exif:$it" }
            .forEach { removeMetadataPath(metadata, it) }
    }

    private fun removeTimeMetadataPaths(metadata: CGMutableImageMetadataRef) {
        // 核心时间标签来自 ExifTagCatalog；xmp 侧的创建/修改时间是 iOS ImageIO 特有路径
        (ExifTagCatalog.TIME_TAG_NAMES.map(::timeMetadataPath) + IOS_EXTRA_TIME_PATHS)
            .forEach { removeMetadataPath(metadata, it) }
    }

    private fun timeMetadataPath(name: String): String =
        if (name == "DateTime") "tiff:$name" else "exif:$name"

    private fun removeDeviceMetadataPaths(metadata: CGMutableImageMetadataRef) {
        // 核心设备标签来自 ExifTagCatalog；xmp:CreatorTool 为 iOS 特有补充路径
        (ExifTagCatalog.DEVICE_TAG_NAMES.map(::deviceMetadataPath) + "xmp:CreatorTool")
            .forEach { removeMetadataPath(metadata, it) }
    }

    private fun deviceMetadataPath(name: String): String = when (name) {
        "Make", "Model", "Software", "Artist", "Copyright" -> "tiff:$name"
        "UserComment" -> "exif:$name"
        else -> "exifEX:$name"
    }

    /** 按 XMP GPSCoordinate 规范格式化为 DDD,MM.mmmmmmK，避免原始 Double 浮点尾数。 */
    private fun formatXmpGpsCoord(decimalDegrees: Double, posRef: String, negRef: String): String {
        val ref = if (decimalDegrees >= 0.0) posRef else negRef
        val absVal = abs(decimalDegrees)
        val deg = absVal.toInt()
        val totalMicroMin = ((absVal - deg) * 60.0 * 1_000_000.0).roundToInt()
        val wholeMin = totalMicroMin / 1_000_000
        val fracMin = (totalMicroMin % 1_000_000).toString().padStart(6, '0')
        return "$deg,$wholeMin.$fracMin$ref"
    }

    private fun parseExifDateToNsDate(exifDate: String?, offsetTime: String?): NSDate? {
        if (exifDate.isNullOrBlank()) return null
        val formatter = NSDateFormatter().apply {
            locale = NSLocale("en_US_POSIX")
            dateFormat = "yyyy:MM:dd HH:mm:ss"
            timeZone = ExifDateTimeUtils.parseOffsetMinutes(offsetTime)?.let { mins ->
                NSTimeZone.timeZoneForSecondsFromGMT(mins * 60L)
            } ?: NSTimeZone.localTimeZone
        }
        return formatter.dateFromString(exifDate)
    }

    private fun CFStringRef?.toKotlinString(): String? {
        val ref = this ?: return null
        CFRetain(ref)
        return CFBridgingRelease(ref) as? String
    }

    private inline fun <T> withCFString(value: String, block: (CFStringRef) -> T): T {
        val cf = CFStringCreateWithCString(kCFAllocatorDefault, value, kCFStringEncodingUTF8)
            ?: error(appStrings().iosCreateCfStringError(value))
        return try {
            block(cf)
        } finally {
            CFRelease(cf)
        }
    }

    companion object {
        // 保护与只读清单的裸名来源是 commonMain ExifTagCatalog；iOS 的 ImageIO 元数据
        // 路径带命名空间前缀，这里负责裸名 → 路径的映射（PixelX/YDimension 为 iOS
        // ImageIO 特有的宽高路径，随 tiff:ImageWidth/Length 一并保护）。
        private val PROTECTED_IOS_KEYS = setOf(
            "tiff:Orientation",
            "exif:ColorSpace",
            "exif:PixelXDimension",
            "exif:PixelYDimension",
            "tiff:ImageWidth",
            "tiff:ImageLength",
        )

        /** 业务约定只读标签（不提供时区编辑；隐私清理 TIME 模式仍可清除）。 */
        private val READ_ONLY_IOS_KEYS: Set<String> =
            ExifTagCatalog.READ_ONLY_TAG_NAMES.map { "exif:$it" }.toSet()

        /** iOS ImageIO 特有的 XMP 时间路径，与目录 TIME 清单一同清除。 */
        private val IOS_EXTRA_TIME_PATHS = listOf(
            "xmp:CreateDate",
            "xmp:ModifyDate",
        )

        fun isRawFormat(mimeType: String, fileName: String): Boolean =
            ImageFormatCatalog.isRawFormat(mimeType, fileName)
    }
}
