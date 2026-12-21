@file:OptIn(ExperimentalForeignApi::class)

package com.fmyron.exifbox.platform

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
import com.fmyron.exifbox.domain.usecase.ImageFormatCatalog
import com.fmyron.exifbox.domain.usecase.currentUtcOffsetMinutes
import com.fmyron.exifbox.i18n.appStrings
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.useContents
import kotlinx.cinterop.value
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
import platform.Foundation.allKeys
import platform.Foundation.localTimeZone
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
import platform.ImageIO.CGImageMetadataTagRef
import platform.ImageIO.CGImageSourceCopyMetadataAtIndex
import platform.ImageIO.CGImageSourceCopyPropertiesAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.CGImageSourceGetType
import platform.ImageIO.CGImageSourceRef
import platform.ImageIO.CGMutableImageMetadataRef
import platform.ImageIO.kCGImageDestinationMergeMetadata
import platform.ImageIO.kCGImageDestinationMetadata
import platform.ImageIO.kCGImageMetadataShouldExcludeGPS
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
import platform.Photos.PHAccessLevelAddOnly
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

        // 相册位置单独留一份：撤销定位要回到「相册里的位置」，而不是文件里可能过期的 GPS
        val albumLocation = phAsset?.location?.let {
            it.coordinate.useContents { latitude to longitude }
        }
        val fileLocation = parseGps(gpsDict)
        // PhotoKit 资产在 iOS 原地编辑只改 PHAsset.location 而不改文件 EXIF，
        // 主坐标优先取相册位置（含被清空为 null 的状态），无 PHAsset 时才退回文件 GPS 字典。
        val (lat, lon) = if (phAsset != null) {
            albumLocation ?: (null to null)
        } else {
            fileLocation ?: (null to null)
        }
        // 只要拿得到 PHAsset，`PHAsset.location` 就一定可读（nil 表示相册确实无位置），
        // 所以 iOS 不需要 locationReadable=false：撤销按相册快照回写就是完整复原。
        // 「相册无位置、文件仍有 GPS」只是两套事实不一致，体现在展示与「存为新图」上，不构成撤销缺陷。

        val isLivePhoto = phAsset != null &&
            (phAsset.mediaSubtypes and PHAssetMediaSubtypePhotoLive) != 0uL

        val isRaw = ImageFormatCatalog.isRawFormat(asset.mimeType, asset.fileName)

        val isoList = exifDict?.objectForKey(kCGImagePropertyExifISOSpeedRatings.toKotlinString()) as? List<*>
        val isoValue = (isoList?.firstOrNull() as? NSNumber)?.intValue

        val focalLengthStr = (exifDict?.objectForKey(kCGImagePropertyExifFocalLength.toKotlinString()) as? NSNumber)
            ?.doubleValue
            ?.let(CameraParamFormat::focalLength)

        val flashStr = (exifDict?.objectForKey(kCGImagePropertyExifFlash.toKotlinString()) as? NSNumber)
            ?.intValue
            ?.let(CameraParamFormat::flash)

        val exposureBiasStr = (exifDict?.objectForKey("ExposureBiasValue") as? NSNumber)
            ?.doubleValue
            ?.let(CameraParamFormat::exposureBias)

        val whiteBalanceStr = (exifDict?.objectForKey("WhiteBalance") as? NSNumber)
            ?.intValue
            ?.let(CameraParamFormat::whiteBalance)

        val fileDateTimeOriginal = exifDict?.objectForKey(kCGImagePropertyExifDateTimeOriginal.toKotlinString()) as? String
        val offsetTimeOriginal = exifDict?.objectForKey(kCGImagePropertyExifOffsetTimeOriginal.toKotlinString()) as? String
        val creationEpochMs = phAsset?.creationDate?.timeIntervalSince1970?.times(1000.0)?.toLong()
        val modifiedEpochMs = phAsset?.modificationDate?.timeIntervalSince1970?.times(1000.0)?.toLong()
        val displayDateTimeOriginal = resolveDisplayDateTimeOriginal(
            fileDateTimeOriginal = fileDateTimeOriginal,
            offsetTimeOriginal = offsetTimeOriginal,
            creationEpochMs = creationEpochMs,
            hasPhAsset = phAsset != null,
        )

        val structured = StructuredMetadata(
            dateTimeOriginal = fileDateTimeOriginal,
            displayDateTimeOriginal = displayDateTimeOriginal,
            createDate = exifDict?.objectForKey(kCGImagePropertyExifDateTimeDigitized.toKotlinString()) as? String,
            modifyDate = tiffDict?.objectForKey(kCGImagePropertyTIFFDateTime.toKotlinString()) as? String,
            offsetTimeOriginal = offsetTimeOriginal,
            assetCreationEpochMs = creationEpochMs,
            fileModifiedEpochMs = modifiedEpochMs,
            latitudeWgs84 = lat,
            longitudeWgs84 = lon,
            assetLocationLatitude = albumLocation?.first,
            assetLocationLongitude = albumLocation?.second,
            assetLocationReadable = phAsset != null,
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

    override suspend fun requestWritePermission(assets: List<PhotoAssetRef>, mode: SaveMode): Boolean {
        // 另存新图只需要「添加到相册」（PHAccessLevelAddOnly），不要为了存一张副本去要完整相册读写权限
        val accessLevel = if (mode == SaveMode.SAVE_AS_NEW) PHAccessLevelAddOnly else PHAccessLevelReadWrite
        return suspendCancellableCoroutine { cont ->
            PHPhotoLibrary.requestAuthorizationForAccessLevel(accessLevel) { status ->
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
        if (ImageFormatCatalog.isRawFormat(asset.mimeType, asset.fileName)) {
            return@withContext SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = SaveErrorCodes.RAW_READ_ONLY,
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
                    errorCode = SaveErrorCodes.READ_ONLY_SHARE_SOURCE,
                    errorMessage = appStrings().iosSharedNoAssetError,
                )
            }
            return@withContext try {
                updateAssetTimeAndLocationInPlace(asset.id, phAsset, patch, overrideCreationDate = null)
            } catch (ce: CancellationException) {
                throw ce
            } catch (throwable: Throwable) {
                throwable.toIosSaveFailure(asset, appStrings().iosInPlaceWriteFailedError)
            }
        }

        // 2. iOS 限制说明：修改任意 EXIF 字段或执行隐私清理时，PhotoKit 不允许直接篡改原字节流
        if (mode == SaveMode.MODIFY_ORIGINAL) {
            return@withContext SaveResult(
                assetId = asset.id,
                success = false,
                errorCode = SaveErrorCodes.IOS_EXIF_INPLACE_UNSUPPORTED,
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

            val (outputData, unappliedRawTags) = rewriteMetadataLosslessly(sourceData, patch)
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
            val warnings = buildList {
                if (asset.isLiveOrMotionPhoto) add(appStrings().iosLivePhotoSaveAsNewWarning)
                if (unappliedRawTags.isNotEmpty()) add(appStrings().rawTagWriteIgnoredWarning(unappliedRawTags))
            }
            SaveResult(
                assetId = asset.id,
                success = true,
                newAssetId = newLocalId,
                warningMessage = warnings.takeIf { it.isNotEmpty() }?.joinToString(" "),
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (throwable: Throwable) {
            throwable.toIosSaveFailure(asset, appStrings().iosSaveNewFailedError)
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

        try {
            val phAsset = runCatching { fetchPhAsset(asset.id) }.getOrNull()
            val isLivePhoto = if (phAsset != null) {
                (phAsset.mediaSubtypes and PHAssetMediaSubtypePhotoLive) != 0uL
            } else {
                asset.isLiveOrMotionPhoto
            }
            if (!isLivePhoto) {
                return@withContext SaveResult(
                    assetId = asset.id,
                    success = false,
                    errorCode = SaveErrorCodes.NOT_MOTION_PHOTO,
                    errorMessage = appStrings().exportStaticNotMotionPhotoError,
                )
            }

            // requestOriginalImageData 仅返回实况照片的静态主帧原始数据（不含配对 .mov），
            // 直接以 PHAssetResourceTypePhoto 写入新资产即可 100% 无损保留原画质、HDR 与全部 EXIF。
            val sourceData = if (phAsset != null) {
                requestOriginalImageData(phAsset, null)
            } else {
                NSData.dataWithContentsOfFile(asset.uriOrPath)
            } ?: error(appStrings().cannotReadOriginalBytesError)

            val (newLocalId, errorMessage) = createPhotoAssetFromData(
                data = sourceData,
                creationDate = phAsset?.creationDate,
                location = phAsset?.location,
            )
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
            throwable.toIosSaveFailure(asset, appStrings().iosSaveNewFailedError)
        }
    }

    override suspend fun restoreSnapshot(
        asset: PhotoAssetRef,
        beforeBundle: PhotoMetadataBundle,
        restoreScopes: Set<RestoreScope>?,
        // iOS 走 PhotoKit 的时间/定位快速路径，不写原始标签；参数保留以对齐跨端契约
        @Suppress("UNUSED_PARAMETER") touchedRawTags: Set<String>?,
    ): SaveResult = withContext(Dispatchers.IO) {
        try {
            val phAsset = fetchPhAsset(asset.id)
                ?: return@withContext SaveResult(
                    assetId = asset.id,
                    success = false,
                    errorCode = SaveErrorCodes.ASSET_MISSING,
                    errorMessage = appStrings().iosAssetNotFoundError,
                )

            val scopes = restoreScopes ?: RestoreScope.entries.toSet()
            if (scopes.isEmpty()) {
                // 本次补丁没有动任何元数据（例如只重命名），无需回写
                return@withContext SaveResult(assetId = asset.id, success = true)
            }
            val restoreTime = RestoreScope.TIME in scopes
            val restoreLocation = RestoreScope.LOCATION in scopes
            // 撤销定位要回到「相册位置」：iOS 原地改定位只写 PHAsset.location，文件里的 GPS 不会跟着更新。
            // 优先用读取时保存的相册位置快照；只有拿不到 PHAsset 的老数据才退回文件 GPS。
            val albumLocationReadable = beforeBundle.structured.assetLocationReadable
            val knownLat = if (albumLocationReadable) {
                beforeBundle.structured.assetLocationLatitude
            } else {
                beforeBundle.structured.latitudeWgs84
            }
            val knownLon = if (albumLocationReadable) {
                beforeBundle.structured.assetLocationLongitude
            } else {
                beforeBundle.structured.longitudeWgs84
            }
            // iOS 的定位撤销以相册快照为准，相册位置总能读到，因此没有「定位无法复原」的分支
            //（partialRestore 是 Android 独有能力：Android 未授予媒体位置权限时 GPS 会被系统剥掉）
            val restorePatch = MetadataPatch(
                // 相册日期以读取时的 PHAsset.creationDate 为准，不用文件 EXIF 时间覆盖用户可能调整过的日期
                newDateTimeOriginal = null,
                // 相册就是定位的事实源：快照里没有相册位置，就说明原本没有定位，撤销时清空即可
                clearLocation = restoreLocation && knownLat == null,
                newLatitudeWgs84 = if (restoreLocation) knownLat else null,
                newLongitudeWgs84 = if (restoreLocation) knownLon else null,
            )
            val originalCreationDate = if (restoreTime) {
                beforeBundle.structured.assetCreationEpochMs?.let {
                    NSDate.dateWithTimeIntervalSince1970(it / 1000.0)
                }
            } else {
                null
            }
            updateAssetTimeAndLocationInPlace(
                assetId = asset.id,
                phAsset = phAsset,
                patch = restorePatch,
                overrideCreationDate = originalCreationDate,
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (throwable: Throwable) {
            throwable.toIosSaveFailure(asset, appStrings().iosInPlaceWriteFailedError)
        }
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
                                    errorCode = if (success) null else SaveErrorCodes.PHOTOKIT_CHANGE_FAILED,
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
    private data class RewriteOutcome(
        val data: NSData,
        /** ImageIO 拒绝写入的原始 Tag（类型不匹配），调用方要转成可见警告。 */
        val unappliedTags: List<String>,
    )

    private fun rewriteMetadataLosslessly(sourceData: NSData, patch: MetadataPatch): RewriteOutcome = memScoped {
        val cfSourceData: CFDataRef = (CFBridgingRetain(sourceData) ?: error(appStrings().iosBridgeNsDataError)).reinterpret()
        val imageSource = CGImageSourceCreateWithData(cfSourceData, null) ?: run {
            CFRelease(cfSourceData)
            error(appStrings().iosImageSourceInitError)
        }

        try {
            val uti = CGImageSourceGetType(imageSource) ?: error(appStrings().iosUnknownUtiError)
            val existingMetadata = CGImageSourceCopyMetadataAtIndex(imageSource, 0u, null)
            // 全清前备份保护清单（与写保护判断用同一个 PROTECTED_IOS_KEYS，避免两份清单漂移）
            val savedProtectedTags = mutableListOf<Pair<String, CGImageMetadataTagRef>>()
            var mutableMetadataToRelease: CGMutableImageMetadataRef? = null
            try {
                existingMetadata?.let { existing ->
                    PROTECTED_IOS_KEYS.forEach { path ->
                        val tag = withCFString(path) { cfPath ->
                            CGImageMetadataCopyTagWithPath(existing, null, cfPath)
                        }
                        if (tag != null) savedProtectedTags += path to tag
                    }
                }

                val isFullWipe = patch.clearsAllMetadata()
                val mutableMetadata = when {
                    isFullWipe -> CGImageMetadataCreateMutable()
                    existingMetadata != null -> CGImageMetadataCreateMutableCopy(existingMetadata)
                    else -> CGImageMetadataCreateMutable()
                } ?: error(appStrings().iosCreateMetadataError)
                mutableMetadataToRelease = mutableMetadata

                // ImageIO 的合并语义（见 CGImageDestination.h / QA1895）：merge = true 时只把给出的标签
                // 「加上/更新」，源文件里被我们删掉的标签会被原样保留。因此：
                // - 只清定位：走 kCGImageMetadataShouldExcludeGPS（定向、保留其它全部元数据）；
                // - 清时间/设备/单条标签：改成 merge = false + 完整副本（整体替换）才真能删掉。
                var requiresMetadataReplacement = isFullWipe
                var requiresGpsExclusion = isFullWipe
                if (isFullWipe) {
                    savedProtectedTags.forEach { (path, tag) ->
                        withCFString(path) { cfPath ->
                            check(CGImageMetadataSetTagWithPath(mutableMetadata, null, cfPath, tag)) {
                                appStrings().iosMetadataWriteFailedError(path)
                            }
                        }
                    }
                    if (savedProtectedTags.none { it.first == "tiff:Orientation" }) {
                        val orientationNum =
                            (readImageProperties(imageSource)[kCGImagePropertyOrientation.toKotlinString()] as? NSNumber)
                                ?.intValue
                        if (orientationNum != null) {
                            setMetadataString(mutableMetadata, "tiff:Orientation", orientationNum.toString())
                        }
                    }
                } else {
                    if (patch.clearsLocationMetadata()) {
                        removeGpsMetadataPaths(mutableMetadata)
                        requiresGpsExclusion = true
                    }
                    if (patch.clearsTimeMetadata()) {
                        removeTimeMetadataPaths(mutableMetadata)
                        requiresMetadataReplacement = true
                    }
                    if (patch.clearsDeviceMetadata()) {
                        removeDeviceMetadataPaths(mutableMetadata)
                        requiresMetadataReplacement = true
                    }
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
                    requiresGpsExclusion = true
                } else if (patch.newLatitudeWgs84 != null && patch.newLongitudeWgs84 != null) {
                    // EXIF GPSLatitude/Longitude 是数值（十进制度），半球走 *Ref；
                    // 早前写 "39,54.1N" 这种 XMP 字符串会与读回逻辑（要求 NSNumber）对不上。
                    val latRef = if (patch.newLatitudeWgs84 >= 0.0) "N" else "S"
                    val lonRef = if (patch.newLongitudeWgs84 >= 0.0) "E" else "W"
                    setMetadataNumber(mutableMetadata, "exif:GPSLatitude", abs(patch.newLatitudeWgs84))
                    setMetadataString(mutableMetadata, "exif:GPSLatitudeRef", latRef)
                    setMetadataNumber(mutableMetadata, "exif:GPSLongitude", abs(patch.newLongitudeWgs84))
                    setMetadataString(mutableMetadata, "exif:GPSLongitudeRef", lonRef)
                }

                if (patch.clearArtist) {
                    removeMetadataPath(mutableMetadata, "tiff:Artist")
                    requiresMetadataReplacement = true
                } else if (patch.newArtist != null) {
                    setMetadataString(mutableMetadata, "tiff:Artist", patch.newArtist)
                }

                if (patch.clearSoftware) {
                    removeMetadataPath(mutableMetadata, "tiff:Software")
                    requiresMetadataReplacement = true
                } else if (patch.newSoftware != null) {
                    setMetadataString(mutableMetadata, "tiff:Software", patch.newSoftware)
                }

                patch.rawTagRemovals.forEach { path ->
                    if (path !in PROTECTED_IOS_KEYS && path !in READ_ONLY_IOS_KEYS) {
                        removeMetadataPath(mutableMetadata, path)
                        requiresMetadataReplacement = true
                    }
                }
                val unappliedRawTags = mutableListOf<String>()
                patch.rawTagOverrides.forEach { (path, value) ->
                    if (path !in PROTECTED_IOS_KEYS && path !in READ_ONLY_IOS_KEYS) {
                        // 数值型 Tag（ISO/FNumber/纬度等）用字符串写会被 ImageIO 拒绝，
                        // 失败要记下来并回报警告，不能照常报「保存成功」
                        if (!setMetadataValue(mutableMetadata, path, value)) {
                            unappliedRawTags += path
                        }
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
                            3,
                            kCFTypeDictionaryKeyCallBacks.ptr,
                            kCFTypeDictionaryValueCallBacks.ptr,
                        ) ?: error(appStrings().iosCreateOptionsError)
                        try {
                            CFDictionarySetValue(cfOptions, kCGImageDestinationMetadata, mutableMetadata)
                            val mergeFlag: CFBooleanRef? =
                                if (requiresMetadataReplacement) kCFBooleanFalse else kCFBooleanTrue
                            CFDictionarySetValue(cfOptions, kCGImageDestinationMergeMetadata, mergeFlag)
                            // GPS 可能同时存在于 EXIF 与 XMP：需要清定位时额外用 ImageIO 的排除开关兜底，
                            // 否则整块替换也可能留下 XMP 侧的位置副本。
                            if (requiresGpsExclusion) {
                                CFDictionarySetValue(cfOptions, kCGImageMetadataShouldExcludeGPS, kCFBooleanTrue)
                            }

                            val errorPtr = alloc<CFErrorRefVar>()
                            val copied = CGImageDestinationCopyImageSource(
                                destination,
                                imageSource,
                                cfOptions,
                                errorPtr.ptr,
                            )
                            if (!copied) {
                                // ImageIO 失败时会把 CFError 塞进 errorPtr；不释放会泄漏
                                // （CFBridgingRetain 与 CFRelease 必须配对，见 CONVENTIONS §4）
                                errorPtr.value?.let { CFRelease(it) }
                                error(appStrings().iosLosslessWriteFailedError)
                            }
                        } finally {
                            CFRelease(cfOptions)
                        }
                    } finally {
                        CFRelease(destination)
                    }

                    if (requiresGpsExclusion) {
                        val outputSource = CGImageSourceCreateWithData(cfOutputData, null)
                            ?: error(appStrings().iosLosslessWriteFailedError)
                        try {
                            val gps = readImageProperties(outputSource)[kCGImagePropertyGPSDictionary.toKotlinString()]
                                as? NSDictionary
                            check(gps == null || gps.allKeys.isEmpty()) {
                                appStrings().iosMetadataRemovalFailedError("GPS")
                            }
                            val metadata = CGImageSourceCopyMetadataAtIndex(outputSource, 0u, null)
                            if (metadata != null) {
                                try {
                                    for (name in ExifTagCatalog.GPS_TAG_NAMES) {
                                        val tag = withCFString("exif:$name") { path ->
                                            CGImageMetadataCopyTagWithPath(metadata, null, path)
                                        }
                                        if (tag != null) {
                                            CFRelease(tag)
                                            error(appStrings().iosMetadataRemovalFailedError(name))
                                        }
                                    }
                                } finally {
                                    CFRelease(metadata)
                                }
                            }
                        } finally {
                            CFRelease(outputSource)
                        }
                    }
                    CFRetain(cfOutputData)
                    return RewriteOutcome(
                        data = CFBridgingRelease(cfOutputData) as NSData,
                        unappliedTags = unappliedRawTags.toList(),
                    )
                } finally {
                    CFRelease(cfOutputData)
                }
            } finally {
                if (mutableMetadataToRelease != null) CFRelease(mutableMetadataToRelease)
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
            readImageProperties(source)
        } finally {
            CFRelease(source)
            CFRelease(cfData)
        }
    }

    private fun readImageProperties(source: CGImageSourceRef): Map<Any?, Any?> {
        val cfProps = CGImageSourceCopyPropertiesAtIndex(source, 0u, null) ?: return emptyMap()
        val nsDict = CFBridgingRelease(cfProps) as? NSDictionary ?: return emptyMap()
        return buildMap {
            val keys = nsDict.allKeys
            for (key in keys) {
                put(key, nsDict.objectForKey(key))
            }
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

        list += fileAssetTag("File:Name", asset.fileName)
        list += fileAssetTag("File:MimeType", asset.mimeType)
        structured.fileSizeBytes?.let { size ->
            list += fileAssetTag("File:SizeBytes", size.toString())
        }
        structured.assetCreationEpochMs?.let { epoch ->
            list += fileAssetTag("Asset:CreationEpochMs", epoch.toString())
        }
        list += fileAssetTag("Asset:LivePhoto", asset.isLiveOrMotionPhoto.toString())

        return list
    }

    /** File/Asset 维度的只读展示项：不可写、仅随读取结果展示（与 Android 端同构的样板收敛）。 */
    private fun fileAssetTag(key: String, value: String) = RawMetadataTag(
        group = "File/Asset",
        key = key,
        displayValue = value,
        rawValue = value,
        isWritable = false,
    )

    private fun setMetadataString(
        metadata: CGMutableImageMetadataRef,
        path: String,
        value: String,
    ) {
        val applied = withCFString(path) { cfPath ->
            withCFString(value) { cfValue ->
                CGImageMetadataSetValueWithPath(metadata, null, cfPath, cfValue)
            }
        }
        check(applied) { appStrings().iosMetadataWriteFailedError(path) }
    }

    /**
     * 按 Tag 期望类型写入原始 Tag：先按字符串写（文本/日期/有理数字符串都能接受），
     * ImageIO 拒绝时再按数值写一次（ISO、FNumber、纬度这类属性要求 `CFNumber`）。
     * 返回是否写成功——失败必须让调用方转成可见警告，不能静默当成功。
     */
    private fun setMetadataValue(
        metadata: CGMutableImageMetadataRef,
        path: String,
        value: String,
    ): Boolean {
        val stringApplied = withCFString(path) { cfPath ->
            withCFString(value) { cfValue ->
                CGImageMetadataSetValueWithPath(metadata, null, cfPath, cfValue)
            }
        }
        if (stringApplied) return true
        val number = value.trim().toDoubleOrNull() ?: return false
        return withCFString(path) { cfPath ->
            val numberRef = CFBridgingRetain(NSNumber(double = number))
            if (numberRef == null) {
                false
            } else {
                try {
                    CGImageMetadataSetValueWithPath(metadata, null, cfPath, numberRef)
                } finally {
                    CFRelease(numberRef)
                }
            }
        }
    }

    /** 写数值型标签（EXIF GPS 坐标等）。ImageIO 的属性读回来是 NSNumber，写字符串会读不回来。 */
    private fun setMetadataNumber(
        metadata: CGMutableImageMetadataRef,
        path: String,
        value: Double,
    ) {
        val applied = withCFString(path) { cfPath ->
            val number = CFBridgingRetain(NSNumber(double = value))
                ?: return@withCFString false
            try {
                CGImageMetadataSetValueWithPath(metadata, null, cfPath, number)
            } finally {
                CFRelease(number)
            }
        }
        check(applied) { appStrings().iosMetadataWriteFailedError(path) }
    }

    private fun removeMetadataPath(
        metadata: CGMutableImageMetadataRef,
        path: String,
    ) {
        withCFString(path) { cfPath ->
            if (!CGImageMetadataRemoveTagWithPath(metadata, null, cfPath)) {
                val remaining = CGImageMetadataCopyTagWithPath(metadata, null, cfPath)
                if (remaining != null) {
                    CFRelease(remaining)
                    error(appStrings().iosMetadataRemovalFailedError(path))
                }
            }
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
        // 核心设备标签来自 ExifTagCatalog；xmp:CreatorTool 与 exif:ImageUniqueID 为 iOS 特有补充路径
        (ExifTagCatalog.DEVICE_TAG_NAMES.map(::deviceMetadataPath) + IOS_EXTRA_DEVICE_PATHS)
            .forEach { removeMetadataPath(metadata, it) }
    }

    private fun deviceMetadataPath(name: String): String = when (name) {
        "Make", "Model", "Software", "Artist", "Copyright" -> "tiff:$name"
        "UserComment", "ImageUniqueID" -> "exif:$name"
        else -> "exifEX:$name"
    }

    /**
     * 展示用拍摄时间：iOS 原地改时间只写 `PHAsset.creationDate`，文件 EXIF 不会跟着改。
     *
     * 文件里没有 `DateTimeOriginal`（截屏、或此前只在相册里改过时间）以及文件时间与相册日期不一致时，
     * 都用相册日期派生展示值；`StructuredMetadata.dateTimeOriginal` 仍保留文件原值，
     * 避免撤销把派生时间当成「原值」写回 EXIF。
     */
    private fun resolveDisplayDateTimeOriginal(
        fileDateTimeOriginal: String?,
        offsetTimeOriginal: String?,
        creationEpochMs: Long?,
        hasPhAsset: Boolean,
    ): String? {
        if (!hasPhAsset || creationEpochMs == null) {
            return fileDateTimeOriginal
        }
        val offsetMinutes = ExifDateTimeUtils.parseOffsetMinutes(offsetTimeOriginal)
            ?: currentUtcOffsetMinutes()
        val albumTime = ExifDateTimeUtils.formatEpochMillisToExif(creationEpochMs, offsetMinutes)
        if (fileDateTimeOriginal == null) {
            return albumTime
        }
        val fileEpochMs = parseExifDateToNsDate(fileDateTimeOriginal, offsetTimeOriginal)
            ?.timeIntervalSince1970
            ?.times(1000.0)
            ?.toLong()
        return if (fileEpochMs != null && abs(creationEpochMs - fileEpochMs) < 1000L) {
            fileDateTimeOriginal
        } else {
            albumTime
        }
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

    private fun Throwable.toIosSaveFailure(asset: PhotoAssetRef, fallbackMessage: String): SaveResult = SaveResult(
        assetId = asset.id,
        success = false,
        errorCode = SaveErrorCodes.IOS_WRITE_ERROR,
        errorMessage = message ?: fallbackMessage,
    )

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

        /** 设备维度里 ImageIO 不在 DEVICE_TAG_NAMES 中、但仍属身份标识的补充路径。 */
        private val IOS_EXTRA_DEVICE_PATHS = listOf(
            "xmp:CreatorTool",
            "exif:ImageUniqueID",
        )
    }
}
