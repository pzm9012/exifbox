package com.fmyron.exifbox.ui.clone

import com.fmyron.exifbox.i18n.strings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.fmyron.exifbox.ui.components.BlurredTopBarBox
import com.fmyron.exifbox.ui.components.PhotoThumbnail
import com.fmyron.exifbox.ui.components.applyTopBarBackdrop
import com.fmyron.exifbox.ui.components.rememberTopBarBackdrop
import com.fmyron.exifbox.ui.components.topBarContainerColor
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

/**
 * 克隆 EXIF 二级页：顶部选择目标照片并展示路径，下方展示可勾选的 EXIF 列表（默认全选），
 * 顶栏右上角对勾图标触发应用写入。
 */
@Composable
fun CloneExifScreen(
    sourceBundle: PhotoMetadataBundle?,
    targetAssets: List<PhotoAssetRef>,
    isProcessing: Boolean,
    onPickTargetPhotos: () -> Unit,
    onApplyClone: (MetadataPatch) -> Unit,
    onBack: () -> Unit,
) {
    val s = strings()
    val items = remember(sourceBundle, s) {
        sourceBundle?.let { ExifClonePlanner.extractCloneableItems(it, s) }.orEmpty()
    }
    var selectedIds by remember(sourceBundle) {
        mutableStateOf(items.map { it.id }.toSet())
    }
    val allSelected = items.isNotEmpty() && selectedIds.size == items.size
    val canApply = sourceBundle != null &&
        targetAssets.isNotEmpty() &&
        selectedIds.isNotEmpty() &&
        !isProcessing

    val cardRadius = CardDefaults.CornerRadius
    val topCardShape = remember(cardRadius) {
        RoundedCornerShape(topStart = cardRadius, topEnd = cardRadius)
    }
    val bottomCardShape = remember(cardRadius) {
        RoundedCornerShape(bottomStart = cardRadius, bottomEnd = cardRadius)
    }

    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberTopBarBackdrop()

    Scaffold(
        topBar = {
            BlurredTopBarBox(backdrop = backdrop) {
                TopAppBar(
                    title = s.cloneExifTitle,
                    largeTitle = s.cloneExifTitle,
                    color = topBarContainerColor(backdrop),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        IconButton(
                            onClick = onBack,
                            enabled = !isProcessing,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                                contentDescription = s.back,
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = {
                                val src = sourceBundle ?: return@IconButton
                                val patch = ExifClonePlanner.buildPatch(src, items, selectedIds)
                                if (patch.hasWritableChanges()) {
                                    onApplyClone(patch)
                                }
                            },
                            enabled = canApply,
                        ) {
                            Icon(
                                painter = rememberSymbolPainter(MiuixIcons.Symbol.Ok),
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .applyTopBarBackdrop(backdrop),
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .overScrollVertical(onOffsetChanged = { scrollBehavior.state.overscrollOffset = it })
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                overscrollEffect = null,
                contentPadding = PaddingValues(
                    top = paddingValues.calculateTopPadding() + 8.dp,
                    bottom = paddingValues.calculateBottomPadding() + 12.dp,
                ),
            ) {
                // 1. 顶部：目标照片与选择照片按钮，选择后展示照片路径
                item(key = "target_section", contentType = "target") {
                    SmallTitle(text = s.cloneTargetSectionTitle)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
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
                                    TextButton(
                                        text = s.selectPhotosButton,
                                        enabled = !isProcessing,
                                        colors = ButtonDefaults.textButtonColorsPrimary(),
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
                                    TextButton(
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
                    SmallTitle(text = s.cloneExifSectionTitle)
                }

                if (items.isEmpty()) {
                    item(key = "exif_empty", contentType = "empty") {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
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
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            color = MiuixTheme.colorScheme.surfaceContainer,
                            shape = topCardShape,
                        ) {
                            Column {
                                CheckboxPreference(
                                    title = s.selectAll,
                                    summary = s.selectedItemsSummary(selectedIds.size, items.size),
                                    checked = allSelected,
                                    onCheckedChange = { checked ->
                                        if (isProcessing) return@CheckboxPreference
                                        selectedIds = if (checked) {
                                            items.map { it.id }.toSet()
                                        } else {
                                            emptySet()
                                        }
                                    },
                                )
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                        }
                    }

                    itemsIndexed(
                        items = items,
                        key = { _, item -> item.id },
                        contentType = { _, _ -> "exif_item" },
                    ) { index, item ->
                        val isLast = index == items.lastIndex
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .then(if (isLast) Modifier.padding(bottom = 12.dp) else Modifier),
                            color = MiuixTheme.colorScheme.surfaceContainer,
                            shape = if (isLast) bottomCardShape else RectangleShape,
                        ) {
                            CheckboxPreference(
                                title = item.label,
                                summary = item.displayValue,
                                checked = item.id in selectedIds,
                                onCheckedChange = { checked ->
                                    if (isProcessing) return@CheckboxPreference
                                    selectedIds = if (checked) {
                                        selectedIds + item.id
                                    } else {
                                        selectedIds - item.id
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
