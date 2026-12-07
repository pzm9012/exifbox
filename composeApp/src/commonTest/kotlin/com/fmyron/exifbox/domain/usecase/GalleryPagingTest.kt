package com.fmyron.exifbox.domain.usecase

import com.fmyron.exifbox.domain.PhotoAssetRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GalleryPagingTest {

    private fun photo(id: String, bucketId: String? = null, bucketName: String? = null) = PhotoAssetRef(
        id = id,
        uriOrPath = "content://media/external/images/media/$id",
        fileName = "IMG_$id.jpg",
        mimeType = "image/jpeg",
        canModifyOriginal = true,
        bucketId = bucketId,
        bucketName = bucketName,
    )

    @Test
    fun appendKeepsOrderAndReportsEndOfList() {
        val first = listOf(photo("1"), photo("2"))
        val more = GalleryPaging.append(first, listOf(photo("3"), photo("4")), pageSize = 4)
        assertEquals(listOf("1", "2", "3", "4"), more.photos.map { it.id })
        assertTrue(more.endReached)

        val partial = GalleryPaging.append(first, listOf(photo("3")), pageSize = 4)
        assertEquals(3, partial.photos.size)
        assertTrue(partial.endReached)

        val notEnd = GalleryPaging.append(first, listOf(photo("3"), photo("4"), photo("5")), pageSize = 3)
        assertFalse(notEnd.endReached)
    }

    @Test
    fun appendDeduplicatesRepeatedRows() {
        // ROM 忽略 OFFSET 时下一页会重复返回已有照片，不能出现重复 key
        val current = listOf(photo("1"), photo("2"))
        val result = GalleryPaging.append(current, listOf(photo("2"), photo("3")), pageSize = 2)
        assertEquals(listOf("1", "2", "3"), result.photos.map { it.id })
    }

    @Test
    fun emptyPageEndsPaging() {
        val result = GalleryPaging.append(listOf(photo("1")), emptyList(), pageSize = 120)
        assertEquals(listOf("1"), result.photos.map { it.id })
        assertTrue(result.endReached)
    }

    @Test
    fun foldersPreferBucketIdAndKeepAllPhotosFirst() {
        val photos = listOf(
            photo("1", bucketId = "100", bucketName = "相机"),
            photo("2", bucketId = "200", bucketName = "截图"),
            // 同名不同 id 的两个相机文件夹：按 id 区分，不合并
            photo("3", bucketId = "101", bucketName = "相机"),
            // 没有 bucketId 的照片只出现在「全部照片」里
            photo("4"),
        )
        val folders = GalleryPaging.folders(photos)
        assertEquals(null, folders.first().id)
        assertEquals(GalleryPaging.ALL_FOLDERS_NAME, folders.first().name)
        // 按名称排序：截图(200) 在 相机(100/101) 之前；同名不同 id 的两个文件夹都保留
        assertEquals(listOf("200", "100", "101"), folders.drop(1).map { it.id })
        assertEquals(listOf("截图", "相机", "相机"), folders.drop(1).map { it.name })
    }

    @Test
    fun filterUsesBucketIdOnly() {
        val photos = listOf(
            photo("1", bucketId = "100", bucketName = "相机"),
            photo("2", bucketId = "101", bucketName = "相机"),
            photo("3"),
        )
        assertEquals(listOf("1"), GalleryPaging.filter(photos, "100").map { it.id })
        assertEquals(3, GalleryPaging.filter(photos, null).size)
    }

    @Test
    fun withAllFolderUsesPlatformListAndSumsCounts() {
        // 平台给的是全量文件夹（可能远超已加载照片），不能被已加载集合截断
        val platformFolders = listOf(
            GalleryFolder(id = "100", name = "相机", count = 320),
            GalleryFolder(id = "200", name = "截图", count = 80),
        )
        val folders = GalleryPaging.withAllFolder(platformFolders, fallbackPhotos = listOf(photo("1")))
        assertEquals(GalleryPaging.ALL_FOLDERS_NAME, folders.first().name)
        assertEquals(400, folders.first().count)
        assertEquals(listOf("200", "100"), folders.drop(1).map { it.id })
        assertEquals(listOf(80, 320), folders.drop(1).map { it.count })
    }

    @Test
    fun withAllFolderFallsBackToLoadedPhotosWhenPlatformReturnsNothing() {
        val photos = listOf(
            photo("1", bucketId = "100", bucketName = "相机"),
            photo("2", bucketId = "200", bucketName = "截图"),
        )
        val folders = GalleryPaging.withAllFolder(emptyList(), fallbackPhotos = photos)
        assertEquals(listOf(null, "200", "100"), folders.map { it.id })
        assertEquals(0, folders.first().count)
    }

    @Test
    fun appendDoesNotStopOnSingleDuplicatePageAndAdvancesRawOffset() {
        val existing = listOf(photo("1"), photo("2"))
        // 第一页全重复（如顶部刚新增了 2 张照片导致窗口顺移）：
        // 不应立刻判定到底，且 nextOffset 按原始页大小推进
        val firstDup = GalleryPaging.append(
            current = existing,
            page = listOf(photo("1"), photo("2")),
            pageSize = 2,
            currentOffset = 2,
            consecutiveDuplicatePages = 0,
        )
        assertEquals(listOf("1", "2"), firstDup.photos.map { it.id })
        assertFalse(firstDup.endReached)
        assertEquals(4, firstDup.nextOffset)
        assertEquals(1, firstDup.consecutiveDuplicatePages)

        // 之后若拉到新照片，重置连续重复计数
        val recovered = GalleryPaging.append(
            current = firstDup.photos,
            page = listOf(photo("3"), photo("4")),
            pageSize = 2,
            currentOffset = firstDup.nextOffset,
            consecutiveDuplicatePages = firstDup.consecutiveDuplicatePages,
        )
        assertEquals(listOf("1", "2", "3", "4"), recovered.photos.map { it.id })
        assertFalse(recovered.endReached)
        assertEquals(6, recovered.nextOffset)
        assertEquals(0, recovered.consecutiveDuplicatePages)

        // 连续达到上限（ROM 真正忽略 OFFSET 反复重吐首页）才判定到底，避免无限循环
        val secondDup = GalleryPaging.append(
            current = firstDup.photos,
            page = listOf(photo("1"), photo("2")),
            pageSize = 2,
            currentOffset = firstDup.nextOffset,
            consecutiveDuplicatePages = firstDup.consecutiveDuplicatePages,
        )
        assertTrue(secondDup.endReached)
        assertEquals(GalleryPaging.MAX_CONSECUTIVE_DUPLICATE_PAGES, secondDup.consecutiveDuplicatePages)
    }

    @Test
    fun partialDuplicateAdvancesNextOffsetByRawPageSizeNotDedupedSize() {
        val current = listOf(photo("1"), photo("2"))
        val res = GalleryPaging.append(
            current = current,
            page = listOf(photo("2"), photo("3")),
            pageSize = 2,
            currentOffset = 2,
            consecutiveDuplicatePages = 0,
        )
        assertEquals(listOf("1", "2", "3"), res.photos.map { it.id })
        assertEquals(4, res.nextOffset)
        assertEquals(0, res.consecutiveDuplicatePages)
        assertFalse(res.endReached)
    }
}
