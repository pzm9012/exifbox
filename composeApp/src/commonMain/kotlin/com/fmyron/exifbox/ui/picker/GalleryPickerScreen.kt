package com.fmyron.exifbox.ui.picker

import com.fmyron.exifbox.i18n.strings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PlatformGallerySource
import com.fmyron.exifbox.domain.usecase.GalleryFolder
import com.fmyron.exifbox.domain.usecase.GalleryPaging
import com.fmyron.exifbox.ui.components.BackNavigationIcon
import com.fmyron.exifbox.ui.components.BlurredTopBarBox
import com.fmyron.exifbox.ui.components.PhotoThumbnail
import com.fmyron.exifbox.ui.components.applyTopBarBackdrop
import com.fmyron.exifbox.ui.components.rememberTopBarBackdrop
import com.fmyron.exifbox.ui.components.topBarContainerColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.fmyron.exifbox.ui.theme.AppButton
import com.fmyron.exifbox.ui.theme.AppCard
import com.fmyron.exifbox.ui.theme.AppInfiniteProgressIndicator
import com.fmyron.exifbox.ui.theme.AppTextButton
import com.fmyron.exifbox.ui.theme.AppToolbarTextButton
import com.fmyron.exifbox.ui.theme.AppOverlayDropdownPreference
import com.fmyron.exifbox.ui.theme.AppScaffold
import com.fmyron.exifbox.ui.theme.AppTopAppBar
import com.fmyron.exifbox.ui.theme.appOverScrollVertical
import com.fmyron.exifbox.ui.theme.rememberAppOverscrollEffect
import com.fmyron.exifbox.ui.theme.appCardHorizontalPadding
import com.fmyron.exifbox.ui.theme.rememberAppScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Android 端应用内置选择器：直接读取 MediaStore 真实 URI，支持文件夹筛选、分页加载、部分权限增量授权与多选。
 */
@Composable
fun GalleryPickerScreen(
    gallerySource: PlatformGallerySource,
    onConfirmSelection: (List<PhotoAssetRef>) -> Unit,
    onBack: () -> Unit,
    isProcessing: Boolean = false,
    onPreviewPhoto: (assets: List<PhotoAssetRef>, index: Int) -> Unit = { _, _ -> },
) {
    val s = strings()
    val scope = rememberCoroutineScope()
    var hasPermission by remember { mutableStateOf(false) }
    var isPartialPermission by remember { mutableStateOf(false) }
    var permissionDenied by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var photos by remember { mutableStateOf<List<PhotoAssetRef>>(emptyList()) }
    var selectedAssets by remember { mutableStateOf<List<PhotoAssetRef>>(emptyList()) }
    var selectedFolderId by remember { mutableStateOf<String?>(null) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var endReached by remember { mutableStateOf(false) }
    var loadMoreFailed by remember { mutableStateOf(false) }
    // 平台返回的全量文件夹清单（Android 直接查 MediaStore）；为空时退回已加载照片推导
    var folderList by remember { mutableStateOf<List<GalleryFolder>>(emptyList()) }
    // 切换文件夹/刷新会让在途分页作废：只有最近一次请求允许提交结果，避免旧文件夹的一页混进新列表
    var loadGeneration by remember { mutableStateOf(0) }

    // 文件夹按 BUCKET_ID 区分；同名相册（不同卷）不会被合并，「全部照片」永远在第一位
    val folders = remember(folderList, photos) { GalleryPaging.withAllFolder(folderList, photos) }
    val activeFolderId = selectedFolderId?.takeIf { id -> folders.any { it.id == id } }
    val activeFolderIndex = folders.indexOfFirst { it.id == activeFolderId }.coerceAtLeast(0)
    val displayedPhotos = remember(photos, activeFolderId) {
        GalleryPaging.filter(photos, activeFolderId)
    }

    suspend fun reloadPhotos(refreshFolders: Boolean = true) {
        loadGeneration += 1
        val generation = loadGeneration
        isLoading = true
        loadError = null
        loadMoreFailed = false
        try {
            val granted = gallerySource.hasReadPermission()
            val pageSize = PlatformGallerySource.DEFAULT_PAGE_SIZE
            if (!granted) {
                if (generation != loadGeneration) return
                hasPermission = false
                isPartialPermission = false
                folderList = emptyList()
                photos = emptyList()
                endReached = true
                return
            }
            val folders = if (refreshFolders) {
                try {
                    gallerySource.loadGalleryFolders()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    // 文件夹清单查不到不影响照片列表，退回到已加载照片推导
                    emptyList()
                }
            } else {
                null
            }
            val firstPage = gallerySource.loadGalleryPhotos(
                limit = pageSize,
                offset = 0,
                bucketId = selectedFolderId,
            )
            // 期间切换过文件夹/刷新过：这一页已经过期，直接丢弃
            if (generation != loadGeneration) return
            hasPermission = true
            isPartialPermission = gallerySource.hasPartialReadPermission()
            folders?.let { folderList = it }
            photos = firstPage
            endReached = firstPage.size < pageSize
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            if (generation != loadGeneration) return
            photos = emptyList()
            isPartialPermission = false
            endReached = true
            loadError = throwable.message ?: s.galleryLoadFailed
        } finally {
            if (generation == loadGeneration) isLoading = false
        }
    }

    suspend fun loadMorePhotos() {
        if (isLoadingMore || endReached || photos.isEmpty()) return
        val generation = loadGeneration
        isLoadingMore = true
        try {
            val pageSize = PlatformGallerySource.DEFAULT_PAGE_SIZE
            val next = gallerySource.loadGalleryPhotos(
                limit = pageSize,
                offset = photos.size,
                bucketId = selectedFolderId,
            )
            // 期间换过文件夹：旧文件夹的这一页不能并进来
            if (generation != loadGeneration) return
            val merged = GalleryPaging.append(photos, next, pageSize)
            photos = merged.photos
            endReached = merged.endReached
            loadMoreFailed = false
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // 加载更多失败不清空已加载内容，给一个可重试的页脚
            if (generation == loadGeneration) loadMoreFailed = true
        } finally {
            if (generation == loadGeneration) isLoadingMore = false
        }
    }

    fun selectFolder(folderId: String?) {
        if (folderId == selectedFolderId) return
        selectedFolderId = folderId
        // 换文件夹重新从第一页开始查，已选照片保留（支持跨相册多选）；文件夹清单不用重查
        loadGeneration += 1
        scope.launch { reloadPhotos(refreshFolders = false) }
    }

    fun requestMorePermissions() {
        scope.launch {
            val granted = try {
                gallerySource.requestReadPermission()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                false
            }
            // false 代表系统没有真正弹窗或用户再次拒绝（含「永久拒绝」），此时只能引导去系统设置
            permissionDenied = !granted
            reloadPhotos()
        }
    }

    LaunchedEffect(Unit) {
        isLoading = true
        loadError = null
        try {
            val alreadyGranted = gallerySource.hasReadPermission()
            if (!alreadyGranted) {
                permissionDenied = !gallerySource.requestReadPermission()
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) {
            // 后续由 reloadPhotos 统一处理错误展示
        }
        reloadPhotos()
    }

    val scrollBehavior = rememberAppScrollBehavior()
    val backdrop = rememberTopBarBackdrop()
    AppScaffold(
        topBar = {
            BlurredTopBarBox(backdrop = backdrop) {
                AppTopAppBar(
                    title = s.galleryTitle,
                    largeTitle = s.galleryTitle,
                    color = topBarContainerColor(backdrop),
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    navigationIcon = { BackNavigationIcon(onBack, enabled = !isProcessing) },
                    actions = {
                        if (selectedAssets.isNotEmpty()) {
                            AppToolbarTextButton(
                                text = s.galleryClear,
                                enabled = !isProcessing,
                                onClick = { selectedAssets = emptyList() },
                            )
                        }
                    },
                )
            }
        },
        bottomBar = {
            if (hasPermission && photos.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MiuixTheme.colorScheme.background)
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = if (selectedAssets.isEmpty()) "" else s.gallerySelectedCount(selectedAssets.size),
                        style = MiuixTheme.textStyles.body2.copy(fontFeatureSettings = "tnum"),
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.weight(1f),
                    )
                    AppButton(
                        onClick = { onConfirmSelection(selectedAssets) },
                        enabled = selectedAssets.isNotEmpty() && !isProcessing,
                        primary = true,
                        minWidth = 76.dp,
                        insideMargin = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                    ) {
                        Text(text = s.confirm)
                    }
                }
            }
        },
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .applyTopBarBackdrop(backdrop)
                .then(
                    if (isLoading || !hasPermission || loadError != null || photos.isEmpty()) {
                        Modifier
                            .padding(paddingValues)
                            .navigationBarsPadding()
                    } else {
                        Modifier
                    },
                ),
        ) {
            when {
                isLoading -> {
                    Column(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AppInfiniteProgressIndicator()
                        Text(
                            text = s.galleryLoading,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }

                !hasPermission -> {
                    PermissionPromptAppCard(
                        title = s.galleryNoPermissionTitle,
                        summary = if (permissionDenied) {
                            s.galleryPermissionDeniedSummary
                        } else {
                            s.galleryPermissionRetrySummary
                        },
                        onRequestMore = { requestMorePermissions() },
                        requestLabel = if (permissionDenied) s.galleryRecheckPermission else s.galleryGrantPermission,
                        onOpenSettings = if (permissionDenied && gallerySource.canOpenAppSettings) {
                            { gallerySource.openAppSettings() }
                        } else {
                            null
                        },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(horizontal = appCardHorizontalPadding())
                            .padding(top = 8.dp),
                    )
                }

                loadError != null -> {
                    AppCard(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = appCardHorizontalPadding())
                            .fillMaxWidth(),
                        insideMargin = PaddingValues(16.dp),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = s.galleryLoadFailed,
                                style = MiuixTheme.textStyles.title4,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = loadError ?: s.unknownError,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            AppButton(
                                onClick = { scope.launch { reloadPhotos() } },
                                primary = true,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(text = s.retry)
                            }
                        }
                    }
                }

                photos.isEmpty() -> {
                    if (isPartialPermission) {
                        PermissionPromptAppCard(
                            title = s.galleryPartialPermissionTitle,
                            summary = s.galleryPartialEmptySummary,
                            onRequestMore = { requestMorePermissions() },
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(horizontal = appCardHorizontalPadding())
                                .padding(top = 8.dp),
                        )
                    } else {
                        AppCard(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .padding(horizontal = appCardHorizontalPadding())
                                .fillMaxWidth(),
                            insideMargin = PaddingValues(16.dp),
                        ) {
                            Text(
                                text = s.galleryEmptyPhotos,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }

                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier
                            .fillMaxSize()
                            .appOverScrollVertical(scrollBehavior)
                            .nestedScroll(scrollBehavior.nestedScrollConnection),
                        overscrollEffect = rememberAppOverscrollEffect(),
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = paddingValues.calculateTopPadding() + 8.dp,
                            bottom = paddingValues.calculateBottomPadding() + 8.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        item(key = "folder_filter", span = { GridItemSpan(maxLineSpan) }) {
                            AppCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp),
                            ) {
                                AppOverlayDropdownPreference(
                                    items = folders.map { folder ->
                                        if (folder.count > 0) s.galleryFolderWithCount(folder.name, folder.count) else folder.name
                                    },
                                    selectedIndex = activeFolderIndex,
                                    title = s.galleryFolderTitle,
                                    showValue = true,
                                    onSelectedIndexChange = { index ->
                                        selectFolder(folders.getOrNull(index)?.id)
                                    },
                                )
                            }
                        }

                        if (isPartialPermission) {
                            item(key = "partial_permission_banner", span = { GridItemSpan(maxLineSpan) }) {
                                PermissionPromptAppCard(
                                    title = s.galleryPartialPermissionTitle,
                                    summary = null,
                                    onRequestMore = { requestMorePermissions() },
                                    modifier = Modifier.padding(bottom = 6.dp),
                                )
                            }
                        }

                        itemsIndexed(displayedPhotos, key = { _, asset -> asset.id }) { index, asset ->
                            val selectionIndex = selectedAssets.indexOfFirst { it.id == asset.id }
                            val isSelected = selectionIndex >= 0
                            GalleryGridTile(
                                asset = asset,
                                selectionOrder = if (isSelected) selectionIndex + 1 else null,
                                onToggleSelect = {
                                    selectedAssets = if (isSelected) {
                                        selectedAssets.filterNot { it.id == asset.id }
                                    } else {
                                        selectedAssets + asset
                                    }
                                },
                                onPreview = {
                                    onPreviewPhoto(displayedPhotos, index)
                                },
                            )
                        }

                        // 滚到底部自动续页（文件夹视图同样按 BUCKET_ID 分页）
                        if (!isLoading && !endReached) {
                            item(key = "load_more_footer", span = { GridItemSpan(maxLineSpan) }) {
                                LoadMoreFooter(
                                    failed = loadMoreFailed,
                                    onLoad = { scope.launch { loadMorePhotos() } },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadMoreFooter(
    failed: Boolean,
    onLoad: () -> Unit,
) {
    if (failed) {
        AppTextButton(
            text = strings().galleryLoadMoreFailed,
            onClick = onLoad,
            textStyle = MiuixTheme.textStyles.footnote1,
            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
        )
        return
    }
    LaunchedEffect(Unit) { onLoad() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppInfiniteProgressIndicator()
        Text(
            text = strings().galleryLoadingMore,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
private fun PermissionPromptAppCard(
    title: String,
    summary: String?,
    onRequestMore: () -> Unit,
    modifier: Modifier = Modifier,
    requestLabel: String = strings().galleryAddMorePhotos,
    onOpenSettings: (() -> Unit)? = null,
) {
    AppCard(
        modifier = modifier.fillMaxWidth(),
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                if (!summary.isNullOrBlank()) {
                    Text(
                        text = summary,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                onOpenSettings?.let { openSettings ->
                    AppTextButton(
                        text = strings().galleryOpenSettings,
                        onClick = openSettings,
                        textStyle = MiuixTheme.textStyles.footnote1,
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        minHeight = 32.dp,
                    )
                }
                AppTextButton(
                    text = requestLabel,
                    onClick = onRequestMore,
                    textStyle = MiuixTheme.textStyles.footnote1,
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    minHeight = 32.dp,
                )
            }
        }
    }
}

@Composable
private fun GalleryGridTile(
    asset: PhotoAssetRef,
    selectionOrder: Int?,
    onToggleSelect: () -> Unit,
    onPreview: () -> Unit,
) {
    val isSelected = selectionOrder != null
    val extBadge = asset.fileName.substringAfterLast('.', "").uppercase()
        .takeIf { it in setOf("HEIC", "HEIF", "DNG", "ARW", "CR2", "CR3", "NEF", "PNG", "WEBP") }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .squircleClip(10.dp)
            .then(
                if (isSelected) {
                    Modifier.squircleBorder(
                        width = 2.5.dp,
                        color = MiuixTheme.colorScheme.primary,
                        cornerRadius = 10.dp,
                    )
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onPreview),
    ) {
        PhotoThumbnail(
            asset = asset,
            modifier = Modifier.fillMaxSize(),
        )

        if (extBadge != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.58f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = extBadge,
                    fontSize = 10.sp,
                    color = Color.White,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(40.dp)
                .clickable(onClick = onToggleSelect)
                .padding(6.dp),
            contentAlignment = Alignment.TopEnd,
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) MiuixTheme.colorScheme.primary
                        else Color.Black.copy(alpha = 0.35f),
                    )
                    .border(1.5.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selectionOrder != null) {
                    Text(
                        text = selectionOrder.toString(),
                        style = MiuixTheme.textStyles.footnote2.copy(
                            fontFeatureSettings = "tnum",
                            fontWeight = FontWeight.Bold,
                        ),
                        color = MiuixTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}
