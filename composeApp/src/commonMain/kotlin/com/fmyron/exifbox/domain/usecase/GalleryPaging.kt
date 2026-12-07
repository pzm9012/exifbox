package com.fmyron.exifbox.domain.usecase

import com.fmyron.exifbox.i18n.appStrings

import com.fmyron.exifbox.domain.PhotoAssetRef

/** 相册分页合并结果：[photos] 为合并后的列表，[endReached] 表示已经到底、无需再加载。 */
data class GalleryPageResult(
    val photos: List<PhotoAssetRef>,
    val endReached: Boolean,
    val nextOffset: Int = photos.size,
    val consecutiveDuplicatePages: Int = 0,
)

/** 相册文件夹筛选项；[id] 为 null 表示「全部照片」，[count] 为 0 表示张数未知。 */
data class GalleryFolder(
    val id: String?,
    val name: String,
    val count: Int = 0,
)

/**
 * 内置相册的分页与文件夹筛选纯逻辑（commonMain，可单测）。
 *
 * 分页不再有「只显示最近 N 张」的硬上限：滚到底部继续取下一页，直到返回条数小于页大小。
 */
object GalleryPaging {

    /** 连续多少页全重复后判定到底，防止异常 ROM 忽略 OFFSET 时无限循环，同时不把单次窗口偏移错判成末页。 */
    const val MAX_CONSECUTIVE_DUPLICATE_PAGES: Int = 2

    val ALL_FOLDERS_NAME: String get() = appStrings().galleryAllFoldersName

    /**
     * 把新一页并入已有列表；重复项按 id 去重，并用独立原始行偏移 [nextOffset] 推进游标，
     * 避免去重后的 `photos.size` 让下一页向回重叠查询。
     */
    fun append(
        current: List<PhotoAssetRef>,
        page: List<PhotoAssetRef>,
        pageSize: Int,
        currentOffset: Int = current.size,
        consecutiveDuplicatePages: Int = 0,
    ): GalleryPageResult {
        val merged = if (page.isEmpty()) current else (current + page).distinctBy { it.id }
        val addedNew = merged.size > current.size
        val nextDuplicates = when {
            page.isEmpty() || page.size < pageSize -> 0
            addedNew -> 0
            else -> consecutiveDuplicatePages + 1
        }
        val nextOffset = currentOffset + page.size
        val endReached = page.size < pageSize || nextDuplicates >= MAX_CONSECUTIVE_DUPLICATE_PAGES
        return GalleryPageResult(
            photos = merged,
            endReached = endReached,
            nextOffset = nextOffset,
            consecutiveDuplicatePages = nextDuplicates,
        )
    }

    /**
     * 由已加载的照片推导文件夹列表（列表接口不可用时的兜底），按 `BUCKET_ID` 去重，
     * 避免多卷/同名相册被合并。第一项固定为「全部照片」（id = null）。
     */
    fun folders(photos: List<PhotoAssetRef>): List<GalleryFolder> {
        val seenIds = linkedSetOf<String>()
        val named = mutableListOf<GalleryFolder>()
        photos.forEach { asset ->
            val id = asset.bucketId ?: return@forEach
            if (seenIds.add(id)) {
                named += GalleryFolder(id = id, name = asset.bucketName ?: id)
            }
        }
        return listOf(GalleryFolder(id = null, name = ALL_FOLDERS_NAME)) +
            named.sortedBy { it.name }
    }

    /**
     * 把平台返回的真实文件夹清单拼上「全部照片」项。
     * 平台清单为空（如部分 ROM 不支持批量查文件夹）时退回 [folders] 的推导结果。
     */
    fun withAllFolder(
        folders: List<GalleryFolder>,
        fallbackPhotos: List<PhotoAssetRef>,
    ): List<GalleryFolder> {
        val named = if (folders.isNotEmpty()) {
            folders.sortedBy { it.name }
        } else {
            folders(fallbackPhotos).drop(1)
        }
        val total = named.sumOf { it.count }
        return listOf(GalleryFolder(id = null, name = ALL_FOLDERS_NAME, count = total)) + named
    }

    /** 按文件夹 id 过滤；null 表示不过滤。 */
    fun filter(photos: List<PhotoAssetRef>, folderId: String?): List<PhotoAssetRef> =
        if (folderId == null) photos else photos.filter { it.bucketId == folderId }
}
