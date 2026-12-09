package com.fmyron.exifbox.ui.clone

import com.fmyron.exifbox.i18n.strings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fmyron.exifbox.domain.MetadataPatch
import com.fmyron.exifbox.domain.PhotoAssetRef
import com.fmyron.exifbox.domain.PhotoMetadataBundle
import com.fmyron.exifbox.domain.usecase.ExifClonePlanner
import com.fmyron.exifbox.ui.components.BackNavigationIcon
import com.fmyron.exifbox.ui.components.BlurredTopBarBox
import com.fmyron.exifbox.ui.components.PhotoThumbnail
import com.fmyron.exifbox.ui.components.applyTopBarBackdrop
import com.fmyron.exifbox.ui.components.rememberTopBarBackdrop
import com.fmyron.exifbox.ui.components.responsiveHorizontalContentPadding
import com.fmyron.exifbox.ui.components.topBarContainerColor
import com.fmyron.exifbox.ui.theme.AppCard
import com.fmyron.exifbox.ui.theme.AppCheckIcon
import com.fmyron.exifbox.ui.theme.AppHorizontalDivider
import com.fmyron.exifbox.ui.theme.AppLinearProgressIndicator
import com.fmyron.exifbox.ui.theme.AppSurface
import com.fmyron.exifbox.ui.theme.appCardCornerRadius
import com.fmyron.exifbox.ui.theme.appCardHorizontalPadding
import com.fmyron.exifbox.ui.theme.AppCheckboxPreference
import com.fmyron.exifbox.ui.theme.AppIconButton
import com.fmyron.exifbox.ui.theme.AppScaffold
import com.fmyron.exifbox.ui.theme.AppSmallTitle
import com.fmyron.exifbox.ui.theme.AppTextButton
import com.fmyron.exifbox.ui.theme.AppTopAppBar
import com.fmyron.exifbox.ui.theme.appOverScrollVertical
import com.fmyron.exifbox.ui.theme.rememberAppOverscrollEffect
import com.fmyron.exifbox.ui.theme.rememberAppScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 克隆 EXIF 二级页：顶部选择目标照片并展示路径，下方展示可勾选的 EXIF 列表（默认全选），
 * 顶栏右上角对勾图标触发应用写入。
 */
@Composable
fun CloneExifScreen(
    sourceBundle: PhotoMetadataBundle?,
    targetAssets: List<PhotoAssetRef>,
    selectedItemIds: Set<String>?,
    isProcessing: Boolean,
    onSelectedItemIdsChange: (Set<String>) -> Unit,
    onPickTargetPhotos: () -> Unit,
    onApplyClone: (MetadataPatch) -> Unit,
    onBack: () -> Unit,
) {
    val s = strings()
    val items = remember(sourceBundle, s) {
        sourceBundle?.let { ExifClonePlanner.extractCloneableItems(it, s) }.orEmpty()
    }
    val allItemIds = remember(items) { items.map { it.id }.toSet() }
    val selectedIds = remember(selectedItemIds, allItemIds) {
        selectedItemIds?.intersect(allItemIds) ?: allItemIds
    }
    val allSelected = items.isNotEmpty() && selectedIds.size == items.size
    val canApply = sourceBundle != null &&
        targetAssets.isNotEmpty() &&
        selectedIds.isNotEmpty() &&
        !isProcessing

    val cardRadius = appCardCornerRadius()
    val topCardShape = remember(cardRadius) {
        RoundedCornerShape(topStart = cardRadius, topEnd = cardRadius)
    }
    val bottomCardShape = remember(cardRadius) {
        RoundedCornerShape(bottomStart = cardRadius, bottomEnd = cardRadius)
    }

    val scrollBehavior = rememberAppScrollBehavior()
    val backdrop = rememberTopBarBackdrop()

    AppScaffold(
        topBar = {
            BlurredTopBarBox(backdrop = backdrop) {
                AppTopAppBar(
                    title = s.cloneExifTitle,
                    largeTitle = s.cloneExifTitle,
                    color = topBarContainerColor(backdrop),
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    navigationIcon = { BackNavigationIcon(onBack, enabled = !isProcessing) },
                    actions = {
                        AppIconButton(
                            onClick = {
                                val src = sourceBundle ?: return@AppIconButton
                                val patch = ExifClonePlanner.buildPatch(src, items, selectedIds)
                                if (patch.hasWritableChanges()) {
                                    onApplyClone(patch)
                                }
                            },
                            enabled = canApply,
                        ) {
                            AppCheckIcon(
                                contentDescription = s.cloneApplyContentDescription,
                                tint = if (canApply) {
                                    MiuixTheme.colorScheme.onSurface
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                            )
                        }
                    },
                )
            }
        },
    ) { paddingValues ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .applyTopBarBackdrop(backdrop),
        ) {
            val (contentStart, contentEnd) = responsiveHorizontalContentPadding(paddingValues, maxWidth)
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .appOverScrollVertical(scrollBehavior)
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                overscrollEffect = rememberAppOverscrollEffect(),
                contentPadding = PaddingValues(
                    start = contentStart,
                    end = contentEnd,
                    top = paddingValues.calculateTopPadding() + 8.dp,
                    bottom = paddingValues.calculateBottomPadding() + 12.dp,
                ),
            ) {
                if (isProcessing) {
                    item(key = "clone_progress", contentType = "progress") {
                        AppLinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }

                // 1. 顶部：目标照片与选择照片按钮，选择后展示照片路径
                item(key = "target_section", contentType = "target") {
                    AppSmallTitle(text = s.cloneTargetSectionTitle)
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = appCardHorizontalPadding())
                            .padding(bottom = 12.dp),
                        insideMargin = PaddingValues(16.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (targetAssets.isEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = s.cloneNoTargetTitle,
                                        modifier = Modifier.weight(1f),
                                        style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Medium),
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    AppTextButton(
                                        text = s.selectPhotosButton,
                                        enabled = !isProcessing,
                                        primary = true,
                                        onClick = onPickTargetPhotos,
                                    )
                                }
                            } else {
                                val primaryTarget = targetAssets.first()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    PhotoThumbnail(
                                        asset = primaryTarget,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .squircleClip(10.dp),
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = if (targetAssets.size == 1) {
                                                primaryTarget.fileName
                                            } else {
                                                s.cloneSelectedTargetsTitle(targetAssets.size)
                                            },
                                            style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Medium),
                                            color = MiuixTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = primaryTarget.displayPath ?: primaryTarget.uriOrPath,
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    AppTextButton(
                                        text = s.selectPhotosButton,
                                        enabled = !isProcessing,
                                        onClick = onPickTargetPhotos,
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. 下方：按需懒加载的 EXIF 勾选列表（避免首帧一次性组合数十行 CheckboxPreference 导致进页卡顿）
                item(key = "exif_section_title", contentType = "title") {
                    AppSmallTitle(text = s.cloneExifSectionTitle)
                }

                if (items.isEmpty()) {
                    item(key = "exif_empty", contentType = "empty") {
                        AppCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = appCardHorizontalPadding())
                                .padding(bottom = 12.dp),
                        ) {
                            Text(
                                text = s.cloneEmptyExifMessage,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                } else {
                    item(key = "exif_select_all", contentType = "select_all") {
                        AppSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = appCardHorizontalPadding()),
                            color = MiuixTheme.colorScheme.surfaceContainer,
                            shape = topCardShape,
                        ) {
                            Column {
                                AppCheckboxPreference(
                                    title = s.selectAll,
                                    summary = s.selectedItemsSummary(selectedIds.size, items.size),
                                    checked = allSelected,
                                    onCheckedChange = { checked ->
                                        if (isProcessing) return@AppCheckboxPreference
                                        onSelectedItemIdsChange(if (checked) allItemIds else emptySet())
                                    },
                                )
                                AppHorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                        }
                    }

                    itemsIndexed(
                        items = items,
                        key = { _, item -> item.id },
                        contentType = { _, _ -> "exif_item" },
                    ) { index, item ->
                        val isLast = index == items.lastIndex
                        AppSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = appCardHorizontalPadding())
                                .then(if (isLast) Modifier.padding(bottom = 12.dp) else Modifier),
                            color = MiuixTheme.colorScheme.surfaceContainer,
                            shape = if (isLast) bottomCardShape else RectangleShape,
                        ) {
                            AppCheckboxPreference(
                                title = item.label,
                                summary = item.displayValue,
                                checked = item.id in selectedIds,
                                onCheckedChange = { checked ->
                                    if (isProcessing) return@AppCheckboxPreference
                                    onSelectedItemIdsChange(if (checked) selectedIds + item.id else selectedIds - item.id)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
