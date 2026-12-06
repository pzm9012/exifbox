package com.fmyron.exifbox.ui.picker

import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PlatformGallerySource
import com.fmyron.exifbox.domain.usecase.GalleryFolder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * 首屏数据：照片 + 文件夹清单 + 是否部分授权。
 *
 * 选图页与宿主预取共用同一份结果类型，避免两边各写一套字段与查询。
 */
data class GalleryFirstPage(
    val photos: List<PhotoAssetRef>,
    val folders: List<GalleryFolder>,
    val isPartialPermission: Boolean,
)

/**
 * 查首屏：文件夹清单与照片**并发**查，凑齐后一起返回。
 *
 * - 照片查询失败向上抛，由调用方决定呈现（选图页给重试入口、预取直接放弃）；
 * - 文件夹查询失败退化为空清单，不影响照片列表；
 * - [bucketId] 为当前文件夹，切相册后取该相册的第一页；`null` 表示全部照片；
 * - [refreshFolders] 为 false 时跳过文件夹查询（切文件夹不需要重查清单）。
 */
suspend fun loadGalleryFirstPage(
    source: PlatformGallerySource,
    bucketId: String? = null,
    refreshFolders: Boolean = true,
): GalleryFirstPage = coroutineScope {
    val pageSize = PlatformGallerySource.DEFAULT_PAGE_SIZE
    val foldersDeferred = if (refreshFolders) {
        async {
            try {
                source.loadGalleryFolders()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                emptyList()
            }
        }
    } else {
        null
    }
    val photos = source.loadGalleryPhotos(limit = pageSize, offset = 0, bucketId = bucketId)
    GalleryFirstPage(
        photos = photos,
        folders = foldersDeferred?.await().orEmpty(),
        isPartialPermission = source.hasPartialReadPermission(),
    )
}
