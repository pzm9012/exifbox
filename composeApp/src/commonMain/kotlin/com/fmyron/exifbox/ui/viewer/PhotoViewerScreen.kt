package com.fmyron.exifbox.ui.viewer

import com.fmyron.exifbox.i18n.strings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.ui.components.BackNavigationIcon
import com.fmyron.exifbox.ui.components.BlurredTopBarBox
import com.fmyron.exifbox.ui.components.PhotoThumbnail
import com.fmyron.exifbox.ui.components.applyTopBarBackdrop
import com.fmyron.exifbox.ui.components.rememberTopBarBackdrop
import com.fmyron.exifbox.ui.components.horizontalDisplayCutoutPadding
import com.fmyron.exifbox.ui.components.safeHorizontalPadding
import com.fmyron.exifbox.ui.components.topBarContainerColor
import kotlin.math.abs
import kotlinx.coroutines.launch
import com.fmyron.exifbox.ui.theme.AppScaffold
import com.fmyron.exifbox.ui.theme.AppTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 照片查看二级页：默认避让顶栏与底栏以完整显示长截图，支持单击切换沉浸全屏、双指缩放、双击放大还原与多图切换。
 */
@Composable
fun PhotoViewerScreen(
    assets: List<PhotoAssetRef>,
    initialPage: Int = 0,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val backdrop = rememberTopBarBackdrop()
    val safeInitialPage = initialPage.coerceIn(0, (assets.size - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(
        initialPage = safeInitialPage,
        pageCount = { assets.size.coerceAtLeast(1) },
    )
    // 初始直接定位到目标索引，避免打开靠后照片时从 0 动画滚到 N 引发大量中间缩略图解码卡顿
    val thumbListState = rememberLazyListState(initialFirstVisibleItemIndex = safeInitialPage)
    var isCurrentZoomed by remember { mutableStateOf(false) }
    var showChrome by remember { mutableStateOf(true) }
    var isFirstPageSync by remember { mutableStateOf(true) }

    LaunchedEffect(pagerState.currentPage) {
        isCurrentZoomed = false
        if (isFirstPageSync) {
            isFirstPageSync = false
            return@LaunchedEffect
        }
        if (assets.size > 1) {
            val distance = abs(pagerState.currentPage - thumbListState.firstVisibleItemIndex)
            if (distance > 10) {
                thumbListState.scrollToItem(pagerState.currentPage)
            } else {
                thumbListState.animateScrollToItem(pagerState.currentPage)
            }
        }
    }

    val currentAsset = assets.getOrNull(pagerState.currentPage)
    val titleText = when {
        currentAsset == null -> strings().viewerTitle
        assets.size > 1 -> "${pagerState.currentPage + 1} / ${assets.size}"
        else -> currentAsset.fileName
    }

    AppScaffold(
        topBar = {
            AnimatedVisibility(
                visible = showChrome,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                BlurredTopBarBox(backdrop = backdrop) {
                    AppTopAppBar(
                        title = titleText,
                        expandable = false,
                        color = topBarContainerColor(backdrop),
                        backdrop = backdrop,
                        navigationIcon = { BackNavigationIcon(onBack) },
                    )
                }
            }
        },
        bottomBar = {
            AnimatedVisibility(
                visible = showChrome && assets.size > 1,
                enter = fadeIn(),
                exit = fadeOut(),
            ) {
                LazyRow(
                    state = thumbListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MiuixTheme.colorScheme.surface.copy(alpha = 0.92f))
                        .navigationBarsPadding()
                        .horizontalDisplayCutoutPadding()
                        .padding(vertical = 10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    itemsIndexed(assets, key = { _, item -> item.id }) { index, asset ->
                        val isSelected = index == pagerState.currentPage
                        PhotoThumbnail(
                            asset = asset,
                            modifier = Modifier
                                .size(if (isSelected) 52.dp else 44.dp)
                                .squircleClip(10.dp)
                                .then(
                                    if (isSelected) {
                                        Modifier.squircleBorder(
                                            width = 2.dp,
                                            color = MiuixTheme.colorScheme.primary,
                                            cornerRadius = 10.dp,
                                        )
                                    } else {
                                        Modifier
                                    },
                                )
                                .clickable {
                                    scope.launch { pagerState.animateScrollToPage(index) }
                                },
                        )
                    }
                }
            }
        },
    ) { paddingValues ->
        val contentTopPadding by animateDpAsState(
            targetValue = if (showChrome) paddingValues.calculateTopPadding() else 0.dp,
            label = "viewerTopPadding",
        )
        val contentBottomPadding by animateDpAsState(
            targetValue = if (showChrome) paddingValues.calculateBottomPadding() else 0.dp,
            label = "viewerBottomPadding",
        )
        val (safeStart, safeEnd) = safeHorizontalPadding(paddingValues)
        val contentStartPadding by animateDpAsState(
            targetValue = if (showChrome) safeStart else 0.dp,
            label = "viewerStartPadding",
        )
        val contentEndPadding by animateDpAsState(
            targetValue = if (showChrome) safeEnd else 0.dp,
            label = "viewerEndPadding",
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .applyTopBarBackdrop(backdrop)
                .padding(
                    start = contentStartPadding,
                    end = contentEndPadding,
                    top = contentTopPadding,
                    bottom = contentBottomPadding,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (assets.isEmpty()) {
                Text(
                    text = strings().viewerEmpty,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            } else {
                HorizontalPager(
                    state = pagerState,
                    userScrollEnabled = !isCurrentZoomed,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    ZoomablePhotoPage(
                        asset = assets[page],
                        isCurrentPage = page == pagerState.currentPage,
                        onSingleTap = { showChrome = !showChrome },
                        onZoomStateChange = { zoomed ->
                            if (page == pagerState.currentPage) {
                                isCurrentZoomed = zoomed
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ZoomablePhotoPage(
    asset: PhotoAssetRef,
    isCurrentPage: Boolean,
    onSingleTap: () -> Unit,
    onZoomStateChange: (Boolean) -> Unit,
) {
    var scale by remember(asset.id) { mutableFloatStateOf(1f) }
    var offset by remember(asset.id) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var imageSize by remember(asset.id) { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(isCurrentPage) {
        if (!isCurrentPage && (scale != 1f || offset != Offset.Zero)) {
            scale = 1f
            offset = Offset.Zero
        }
    }

    LaunchedEffect(scale) {
        onZoomStateChange(scale > 1.02f)
    }

    fun clampOffset(raw: Offset, currentScale: Float): Offset {
        if (currentScale <= 1f || containerSize == IntSize.Zero) return Offset.Zero
        val bounds = calculateViewerPanBounds(
            containerSize = containerSize,
            imageSize = imageSize,
            scale = currentScale,
        )
        return Offset(
            x = raw.x.coerceIn(-bounds.x, bounds.x),
            y = raw.y.coerceIn(-bounds.y, bounds.y),
        )
    }

    LaunchedEffect(containerSize, imageSize) {
        if (scale > 1f) {
            offset = clampOffset(offset, scale)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(asset.id) {
                detectTapGestures(
                    onTap = { onSingleTap() },
                    onDoubleTap = {
                        if (scale > 1.02f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                            offset = Offset.Zero
                        }
                    },
                )
            }
            .pointerInput(asset.id) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()

                        if (pointerCount >= 2 || scale > 1.02f) {
                            val newScale = (scale * zoomChange).coerceIn(1f, 5f)
                            scale = newScale
                            offset = clampOffset(offset + panChange, newScale)
                            event.changes.forEach { change ->
                                if (change.positionChanged()) {
                                    change.consume()
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        PhotoThumbnail(
            asset = asset,
            contentScale = ContentScale.Fit,
            highResolution = true,
            onImageSizeLoaded = { imageSize = it },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                },
        )
    }
}

/**
 * 计算 ContentScale.Fit 下图片缩放后的最大平移边界（半幅）：
 * 按图片实际拟合尺寸而非容器尺寸限幅，避免平板横屏看竖图或竖屏看宽图时拖出大块空白。
 */
internal fun calculateViewerPanBounds(
    containerSize: IntSize,
    imageSize: IntSize,
    scale: Float,
): Offset {
    if (scale <= 1f || containerSize.width <= 0 || containerSize.height <= 0) {
        return Offset.Zero
    }
    val containerWidth = containerSize.width.toFloat()
    val containerHeight = containerSize.height.toFloat()
    val fittedWidth: Float
    val fittedHeight: Float
    if (imageSize.width > 0 && imageSize.height > 0) {
        val containerRatio = containerWidth / containerHeight
        val imageRatio = imageSize.width.toFloat() / imageSize.height.toFloat()
        if (imageRatio > containerRatio) {
            fittedWidth = containerWidth
            fittedHeight = containerWidth / imageRatio
        } else {
            fittedHeight = containerHeight
            fittedWidth = containerHeight * imageRatio
        }
    } else {
        fittedWidth = containerWidth
        fittedHeight = containerHeight
    }
    val maxX = ((fittedWidth * scale - containerWidth) / 2f).coerceAtLeast(0f)
    val maxY = ((fittedHeight * scale - containerHeight) / 2f).coerceAtLeast(0f)
    return Offset(maxX, maxY)
}
