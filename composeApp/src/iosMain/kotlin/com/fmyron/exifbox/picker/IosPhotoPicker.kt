@file:OptIn(ExperimentalForeignApi::class)

package com.fmyron.exifbox.picker

import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.usecase.ImageFormatCatalog
import com.fmyron.exifbox.platform.IosExifRepository
import com.fmyron.exifbox.ui.workbench.PlatformPhotoPicker
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Photos.PHAsset
import platform.Photos.PHAssetMediaSubtypePhotoLive
import platform.Photos.PHAssetResource
import platform.Photos.PHPhotoLibrary
import platform.PhotosUI.PHPickerConfiguration
import platform.PhotosUI.PHPickerFilter
import platform.PhotosUI.PHPickerResult
import platform.PhotosUI.PHPickerViewController
import platform.PhotosUI.PHPickerViewControllerDelegateProtocol
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UniformTypeIdentifiers.UTTypeImage
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.coroutines.resume

class IosPhotoPicker : PlatformPhotoPicker {

    // 强引用持有 Delegate 直到 PHPickerViewController 完成回调
    private var activeDelegate: PHPickerViewControllerDelegateProtocol? = null

    override suspend fun pickPhotos(): List<PhotoAssetRef> {
        val rawResults = presentPicker()
        if (rawResults.isEmpty()) return emptyList()
        return resolvePickerResults(rawResults)
    }

    private suspend fun presentPicker(): List<PHPickerResult> = suspendCancellableCoroutine { cont ->
        dispatch_async(dispatch_get_main_queue()) {
            val presenter = findTopViewController()
            if (presenter == null) {
                if (cont.isActive) cont.resume(emptyList())
                return@dispatch_async
            }

            val configuration = PHPickerConfiguration(photoLibrary = PHPhotoLibrary.sharedPhotoLibrary()).apply {
                filter = PHPickerFilter.imagesFilter()
                selectionLimit = 0
            }

            val picker = PHPickerViewController(configuration = configuration)
            val delegate = object : NSObject(), PHPickerViewControllerDelegateProtocol {
                override fun picker(picker: PHPickerViewController, didFinishPicking: List<*>) {
                    picker.dismissViewControllerAnimated(true, completion = null)
                    activeDelegate = null
                    val results = didFinishPicking.filterIsInstance<PHPickerResult>()
                    if (cont.isActive) {
                        cont.resume(results)
                    }
                }
            }
            activeDelegate = delegate
            picker.delegate = delegate
            presenter.presentViewController(picker, animated = true, completion = null)

            cont.invokeOnCancellation {
                dispatch_async(dispatch_get_main_queue()) {
                    activeDelegate = null
                    picker.dismissViewControllerAnimated(false, completion = null)
                }
            }
        }
    }

    private suspend fun resolvePickerResults(results: List<PHPickerResult>): List<PhotoAssetRef> {
        val resolved = mutableListOf<PhotoAssetRef>()
        for (result in results) {
            val assetId = result.assetIdentifier
            // 分支条件必须是「真的取到了 PHAsset」：有限权限/资产被删等情况下 assetIdentifier 仍然非空，
            // 但 PHAsset 查不到，照旧当成库内资产会让仓储把 identifier 当文件路径去读，整张照片打不开。
            val phAsset = assetId?.let {
                PHAsset.fetchAssetsWithLocalIdentifiers(listOf(it), null).firstObject as? PHAsset
            }
            if (assetId != null && phAsset != null) {
                val resource = PHAssetResource.assetResourcesForAsset(phAsset)
                    .firstOrNull() as? PHAssetResource
                val fileName = resource?.originalFilename ?: "photo_${assetId.take(8)}.jpg"
                val mimeType = utiToMimeType(resource?.uniformTypeIdentifier, fileName)
                val isLive = (phAsset.mediaSubtypes and PHAssetMediaSubtypePhotoLive) != 0uL
                val isRaw = IosExifRepository.isRawFormat(mimeType, fileName)

                resolved += PhotoAssetRef(
                    id = assetId,
                    uriOrPath = assetId,
                    fileName = fileName,
                    mimeType = mimeType,
                    canModifyOriginal = !isRaw,
                    isLiveOrMotionPhoto = isLive,
                )
            } else {
                // 拿不到库内资产时退化为临时副本：只读、只能另存，但仍可正常编辑
                loadTemporaryCopy(result)?.let { resolved += it }
            }
        }
        return resolved
    }

    private suspend fun loadTemporaryCopy(result: PHPickerResult): PhotoAssetRef? =
        suspendCancellableCoroutine { cont ->
            val typeId = UTTypeImage.identifier
            result.itemProvider.loadFileRepresentationForTypeIdentifier(typeId) { url, _ ->
                if (url == null) {
                    if (cont.isActive) cont.resume(null)
                    return@loadFileRepresentationForTypeIdentifier
                }
                val fileName = url.lastPathComponent ?: "picked_photo.jpg"
                val tempDir = NSTemporaryDirectory()
                val targetPath = "$tempDir${NSUUID().UUIDString}_$fileName"
                val targetUrl = NSURL.fileURLWithPath(targetPath)
                val copied = NSFileManager.defaultManager.copyItemAtURL(url, toURL = targetUrl, error = null)
                val ref = if (copied) {
                    PhotoAssetRef(
                        id = targetPath,
                        uriOrPath = targetPath,
                        fileName = fileName,
                        mimeType = utiToMimeType(null, fileName),
                        canModifyOriginal = false,
                    )
                } else {
                    null
                }
                if (cont.isActive) cont.resume(ref)
            }
        }

    private fun findTopViewController(): UIViewController? {
        val scenes = UIApplication.sharedApplication.connectedScenes
        var rootVc: UIViewController? = null
        for (scene in scenes) {
            val windowScene = scene as? UIWindowScene ?: continue
            for (winObj in windowScene.windows) {
                val window = winObj as? UIWindow ?: continue
                if (window.isKeyWindow()) {
                    rootVc = window.rootViewController
                    break
                }
            }
            if (rootVc != null) break
        }
        if (rootVc == null) {
            rootVc = UIApplication.sharedApplication.keyWindow?.rootViewController
        }
        var top = rootVc
        while (top?.presentedViewController != null) {
            top = top.presentedViewController
        }
        return top
    }

    private fun utiToMimeType(uti: String?, fileName: String): String {
        return when (uti?.lowercase()) {
            "public.heic", "public.heif" -> "image/heic"
            "public.png" -> "image/png"
            "org.webmproject.webp" -> "image/webp"
            "com.adobe.raw-image", "public.camera-raw-image" -> "image/x-adobe-dng"
            "public.jpeg" -> "image/jpeg"
            else -> ImageFormatCatalog.mimeFromExtension(fileName) ?: "image/jpeg"
        }
    }
}
