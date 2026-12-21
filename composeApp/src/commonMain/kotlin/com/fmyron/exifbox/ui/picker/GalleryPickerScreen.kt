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
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PlatformGallerySource
import com.fmyron.exifbox.domain.usecase.GalleryFolder
import com.fmyron.exifbox.domain.usecase.GalleryPaging
import com.fmyron.exifbox.ui.components.BackNavigationIcon
import com.fmyron.exifbox.ui.components.BlurredTopBarBox
import com.fmyron.exifbox.ui.components.GalleryGridMinTileSize
import com.fmyron.exifbox.ui.components.MaxContentWidth
import com.fmyron.exifbox.ui.components.PhotoThumbnail
import com.fmyron.exifbox.ui.components.horizontalDisplayCutoutPadding
import com.fmyron.exifbox.ui.components.safeHorizontalPadding
import com.fmyron.exifbox.ui.components.applyTopBarBackdrop
import com.fmyron.exifbox.ui.components.rememberTopBarBackdrop
import com.fmyron.exifbox.ui.components.topBarContainerColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.fmyron.exifbox.ui.theme.AppButton
import com.fmyron.exifbox.ui.theme.AppCard
import com.fmyron.exifbox.ui.theme.AppInfiniteProgressIndicator
import com.fmyron.exifbox.ui.theme.AppTextButton
import com.fmyron.exifbox.ui.theme.AppToolbarTextButton
import com.fmyron.exifbox.ui.theme.AppOverlayDropdownPreference
import com.fmyron.exifbox.ui.theme.AppScaffold
import com.fmyron.exifbox.ui.theme.MaterialRoundedIcons
import top.yukonga.miuix.kmp.basic.Icon
import com.fmyron.exifbox.ui.theme.AppTopAppBar
import com.fmyron.exifbox.ui.theme.appOverScrollVertical
import com.fmyron.exifbox.ui.theme.rememberAppOverscrollEffect
import com.fmyron.exifbox.ui.theme.appCardHorizontalPadding
import com.fmyron.exifbox.ui.theme.rememberAppScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 底部确认栏占位高度：确认栏是内容区内的浮层（不是 Scaffold bottomBar），
 * 预留固定高度可以让网格 contentPadding 恒定，避免「数据到位 → 确认栏出现 → 整个网格重排」。
 */
private val ConfirmBarSpace = 88.dp

/**
 * 转场窗口里只提交一次状态，且**等转场完全停稳再提交**：
 * 滑入过程中本页保持轻量（顶栏 + 加载指示），重内容在动画结束后一次性组合。
 *
 * 这是产品取舍：宁可内容晚约一个转场（miuix-nav 默认 500ms）出现，也不要在动画尾段插入重帧。
 * 如果哪天真要提速，正确做法是缩短该路由的转场或预取数据，而不是在这里提前放行。
 */
private const val NAV_SETTLE_TIMEOUT_MS = 800L

/**
 * Android 端应用内置选择器：直接读取 MediaStore 真实 URI，支持文件夹筛选、分页加载、部分权限增量授权与多选。
 *
 * 进入本页的卡顿来自「转场期间每帧都要绘制两页内容」：页面本身静止时是顺滑的（去掉转场即可复现），
 * 所以这里不在转场里做重活：
 * 1. 文件夹清单与首屏照片并发查、一次性提交；
 * 2. 提交前等转场停稳（`LocalNavTransitionScope.isRunning` + 超时兜底），
 *    滑入的这一页在动画期间只有顶栏和加载指示，重内容在动画结束后组合一次。
 */
@Composable
fun GalleryPickerScreen(
    gallerySource: PlatformGallerySource,
    onConfirmSelection: (List<PhotoAssetRef>) -> Unit,
    onBack: () -> Unit,
    isProcessing: Boolean = false,
    prefetch: Deferred<GalleryFirstPage?>? = null,
    onPrefetchConsumed: () -> Unit = {},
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
    var nextOffset by remember { mutableStateOf(0) }
    var consecutiveDuplicatePages by remember { mutableStateOf(0) }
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

    // 本页所在路由的转场状态（miuix-nav 提供的粗粒度信号，读它不会引起每帧重组）
    val navScope = LocalNavTransitionScope.current

    /** 等进入本页的转场完全停稳；信号异常时按超时放行，绝不把内容卡死。 */
    suspend fun awaitNavigationSettled() {
        if (!navScope.isRunning) return
        withTimeoutOrNull(NAV_SETTLE_TIMEOUT_MS) {
            while (navScope.isRunning) {
                withFrameNanos { }
            }
        }
    }

    suspend fun loadMorePhotos() {
        if (isLoadingMore || endReached || photos.isEmpty()) return
        val generation = loadGeneration
        isLoadingMore = true
        try {
            val pageSize = PlatformGallerySource.DEFAULT_PAGE_SIZE
            var currentPhotos = photos
            var cursorOffset = nextOffset
            var dupCount = consecutiveDuplicatePages
            var reachedEnd = false
            // 若当前页因顶部新增照片等窗口漂移全为重复且尚未触达连续重复上限，自动推进游标取下一页
            while (!reachedEnd) {
                val next = gallerySource.loadGalleryPhotos(
                    limit = pageSize,
                    offset = cursorOffset,
                    bucketId = selectedFolderId,
                )
                // 期间换过文件夹：旧文件夹的这一页不能并进来
                if (generation != loadGeneration) return
                val merged = GalleryPaging.append(
                    current = currentPhotos,
                    page = next,
                    pageSize = pageSize,
                    currentOffset = cursorOffset,
                    consecutiveDuplicatePages = dupCount,
                )
                val addedNew = merged.photos.size > currentPhotos.size
                currentPhotos = merged.photos
                cursorOffset = merged.nextOffset
                dupCount = merged.consecutiveDuplicatePages
                reachedEnd = merged.endReached
                if (addedNew || reachedEnd) break
            }
            photos = currentPhotos
            nextOffset = cursorOffset
            consecutiveDuplicatePages = dupCount
            endReached = reachedEnd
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

    /** 首屏数据到位后一次性提交：页面与预取两条路径共用，避免提交逻辑各写一遍。 */
    fun commitFirstPage(page: GalleryFirstPage, applyFolders: Boolean = true) {
        hasPermission = true
        isPartialPermission = page.isPartialPermission
        photos = page.photos
        nextOffset = page.photos.size
        consecutiveDuplicatePages = 0
        endReached = page.photos.size < PlatformGallerySource.DEFAULT_PAGE_SIZE
        if (applyFolders) folderList = page.folders
        isLoading = false
    }

    suspend fun reloadPhotos(refreshFolders: Boolean = true) {
        loadGeneration += 1
        val generation = loadGeneration
        // 换文件夹/刷新会让在途续页作废：那个协程的 finally 因代号不匹配不会再复位，
        // 这里必须显式清掉，否则本页从此不再触发分页（只能看到首屏 120 张）。
        isLoadingMore = false
        isLoading = true
        loadError = null
        loadMoreFailed = false
        try {
            val granted = gallerySource.hasReadPermission()
            if (!granted) {
                if (generation != loadGeneration) return
                hasPermission = false
                isPartialPermission = false
                folderList = emptyList()
                photos = emptyList()
                nextOffset = 0
                consecutiveDuplicatePages = 0
                endReached = true
                return
            }
            // 文件夹清单与首屏照片并发查，凑齐后一次性提交：
            // 转场窗口里只允许发生一次状态变更，避免「照片先到 → 文件夹后到」把一帧拆成两帧。
            val page = loadGalleryFirstPage(
                source = gallerySource,
                bucketId = selectedFolderId,
                refreshFolders = refreshFolders,
            )
            // 转场还在跑就先别提交：滑入中的这一页保持轻量（顶栏 + 加载指示），
            // 避免每帧同时绘制「重内容 + 被覆盖页」。
            awaitNavigationSettled()
            // 期间切换过文件夹/刷新过：这一页已经过期，直接丢弃
            if (generation != loadGeneration) return
            commitFirstPage(page, applyFolders = refreshFolders)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            if (generation != loadGeneration) return
            photos = emptyList()
            nextOffset = 0
            consecutiveDuplicatePages = 0
            isPartialPermission = false
            endReached = true
            loadError = throwable.message ?: s.galleryLoadFailed
        } finally {
            if (generation == loadGeneration) isLoading = false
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
        // 宿主在进页前已开始预取：挂载后**立刻**把引用接过来并通知宿主置空。
        // 必须早于 await：等待期间用户可能立刻返回，effect 被取消会抛 CancellationException，
        // 若把 onPrefetchConsumed() 放在 await 之后，宿主的 galleryPrefetch 会永久残留，
        // 下次进相册就复用旧快照（新拍的照片刷不出来）。
        val pendingPrefetch = prefetch
        if (pendingPrefetch != null) {
            onPrefetchConsumed()
            val result = try {
                pendingPrefetch.await()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                null
            }
            if (result != null) {
                // 预取结果同样等转场停稳才提交，保证滑入期间这一页是轻的。
                awaitNavigationSettled()
                commitFirstPage(result)
                return@LaunchedEffect
            }
        }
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
    // 大字体下确认栏会变高，预留高度跟着字体缩放走，避免最后一行被浮层压住。
    val confirmBarSpace = ConfirmBarSpace * LocalDensity.current.fontScale.coerceIn(1f, 1.6f)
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
    ) { paddingValues ->
        val (gridStartPadding, gridEndPadding) = safeHorizontalPadding(
            scaffoldPadding = paddingValues,
            baseStart = 12.dp,
            baseEnd = 12.dp,
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .applyTopBarBackdrop(backdrop),
        ) {
            // 网格常驻：加载中/无权限/出错/空相册都只在它上面叠覆盖层，
            // 数据到位时不再销毁重建子树，也不会因为底部栏出现而整体重排。
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = GalleryGridMinTileSize),
                modifier = Modifier
                    .fillMaxSize()
                    .appOverScrollVertical(scrollBehavior)
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                overscrollEffect = rememberAppOverscrollEffect(),
                contentPadding = PaddingValues(
                    start = gridStartPadding,
                    end = gridEndPadding,
                    top = paddingValues.calculateTopPadding() + 8.dp,
                    bottom = paddingValues.calculateBottomPadding() + 8.dp + confirmBarSpace,
                ),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (hasPermission && photos.isNotEmpty()) {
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

                val selectedOrderById = selectedAssets.withIndex().associate { (i, a) -> a.id to (i + 1) }
                itemsIndexed(displayedPhotos, key = { _, asset -> asset.id }) { index, asset ->
                    val selectionOrder = selectedOrderById[asset.id]
                    val isSelected = selectionOrder != null
                    GalleryGridTile(
                        asset = asset,
                        selectionOrder = selectionOrder,
                        detectLiveOrMotionPhoto = gallerySource::detectLiveOrMotionPhoto,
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

            GalleryStatusOverlay(
                isLoading = isLoading,
                hasPermission = hasPermission,
                isPartialPermission = isPartialPermission,
                permissionDenied = permissionDenied,
                loadError = loadError,
                photosEmpty = photos.isEmpty(),
                canOpenAppSettings = gallerySource.canOpenAppSettings,
                onRequestMore = { requestMorePermissions() },
                onOpenAppSettings = { gallerySource.openAppSettings() },
                onRetry = { scope.launch { reloadPhotos() } },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = paddingValues.calculateTopPadding())
                    .navigationBarsPadding()
                    .horizontalDisplayCutoutPadding(),
            )

            // 确认栏是浮层而不是 Scaffold bottomBar：出现时只多画一条，不改变内容区高度。
            if (hasPermission && photos.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(MiuixTheme.colorScheme.background)
                        .navigationBarsPadding()
                        .horizontalDisplayCutoutPadding(),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = MaxContentWidth)
                            .fillMaxWidth()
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
            }
        }
    }
}

/**
 * 选图页的状态覆盖层：加载中 / 无权限 / 加载失败 / 空相册。
 *
 * 与网格并列组合而不是互斥替换——网格始终在场，覆盖层出现或消失都不会触发子树重建。
 */
@Composable
private fun GalleryStatusOverlay(
    isLoading: Boolean,
    hasPermission: Boolean,
    isPartialPermission: Boolean,
    permissionDenied: Boolean,
    loadError: String?,
    photosEmpty: Boolean,
    canOpenAppSettings: Boolean,
    onRequestMore: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val s = strings()
    Box(modifier = modifier) {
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
                    onRequestMore = onRequestMore,
                    requestLabel = if (permissionDenied) s.galleryRecheckPermission else s.galleryGrantPermission,
                    onOpenSettings = if (permissionDenied && canOpenAppSettings) onOpenAppSettings else null,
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
                            text = loadError,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        AppButton(
                            onClick = onRetry,
                            primary = true,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(text = s.retry)
                        }
                    }
                }
            }

            photosEmpty -> {
                if (isPartialPermission) {
                    PermissionPromptAppCard(
                        title = s.galleryPartialPermissionTitle,
                        summary = s.galleryPartialEmptySummary,
                        onRequestMore = onRequestMore,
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

private val BADGED_EXTENSIONS = setOf("HEIC", "HEIF", "DNG", "ARW", "CR2", "CR3", "NEF", "PNG", "WEBP")

@Composable
private fun GalleryGridTile(
    asset: PhotoAssetRef,
    selectionOrder: Int?,
    detectLiveOrMotionPhoto: suspend (PhotoAssetRef) -> Boolean,
    onToggleSelect: () -> Unit,
    onPreview: () -> Unit,
) {
    val isSelected = selectionOrder != null
    val extBadge = asset.fileName.substringAfterLast('.', "").uppercase()
        .takeIf { it in BADGED_EXTENSIONS }
    val isMotionPhoto by produceState(
        initialValue = asset.isLiveOrMotionPhoto,
        key1 = asset.id,
    ) {
        if (!asset.isLiveOrMotionPhoto) {
            value = detectLiveOrMotionPhoto(asset)
        }
    }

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

        if (isMotionPhoto) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.58f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = MaterialRoundedIcons.MotionPhoto,
                    contentDescription = strings().sectionMotionPhoto,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp),
                )
            }
        }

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
