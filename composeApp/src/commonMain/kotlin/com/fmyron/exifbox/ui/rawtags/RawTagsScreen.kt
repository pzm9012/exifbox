package com.fmyron.exifbox.ui.rawtags

import com.fmyron.exifbox.i18n.strings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Box
import com.fmyron.exifbox.domain.RawMetadataTag
import com.fmyron.exifbox.ui.components.BlurredTopBarBox
import com.fmyron.exifbox.ui.components.applyTopBarBackdrop
import com.fmyron.exifbox.ui.components.rememberTopBarBackdrop
import com.fmyron.exifbox.ui.components.topBarContainerColor
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Filter
import top.yukonga.miuix.kmp.icon.symbol.Lock
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.window.WindowDialog

/**
 * 原始元数据列表视图：按 EXIF / TIFF / GPS / XMP / File/Asset 分组折叠展示，
 * 支持关键词搜索、仅看已改项过滤、修改项 diff 高亮与单条 Tag 改写/删除。
 */
@Composable
fun RawTagsScreen(
    tags: List<RawMetadataTag>,
    overrides: Map<String, String>,
    removals: Set<String>,
    onSetOverride: (key: String, newValue: String) -> Unit,
    onMarkRemoval: (key: String) -> Unit,
    onRevertTag: (key: String) -> Unit,
    onBack: () -> Unit,
) {
    val s = strings()
    var query by remember { mutableStateOf("") }
    var onlyModified by remember { mutableStateOf(false) }
    var collapsedGroups by remember { mutableStateOf<Set<String>>(emptySet()) }
    var editingTag by remember { mutableStateOf<RawMetadataTag?>(null) }
    var editValueInput by remember { mutableStateOf("") }

    val modifiedKeys = remember(overrides, removals) { overrides.keys + removals }

    val groupedTags = remember(tags, query, onlyModified, modifiedKeys) {
        val filtered = tags.filter { tag ->
            val matchesModified = !onlyModified || tag.key in modifiedKeys
            val matchesQuery = query.isBlank() ||
                tag.key.contains(query, ignoreCase = true) ||
                tag.displayValue.contains(query, ignoreCase = true) ||
                tag.group.contains(query, ignoreCase = true)
            matchesModified && matchesQuery
        }
        filtered.groupBy { it.group }
    }

    val scrollBehavior = MiuixScrollBehavior()
    val backdrop = rememberTopBarBackdrop()

    Scaffold(
        topBar = {
            BlurredTopBarBox(backdrop = backdrop) {
                TopAppBar(
                    title = s.rawTagsTitle,
                    largeTitle = s.rawTagsTitle,
                    color = topBarContainerColor(backdrop),
                    scrollBehavior = scrollBehavior,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Back),
                            contentDescription = s.back,
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { onlyModified = !onlyModified }) {
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Filter),
                            contentDescription = if (onlyModified) s.rawTagsShowAll else s.rawTagsOnlyModified,
                            tint = if (onlyModified) {
                                MiuixTheme.colorScheme.primary
                            } else {
                                MiuixTheme.colorScheme.onSurface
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
        ) {
            TextField(
                value = query,
                onValueChange = { query = it },
                label = s.rawTagsSearchLabel,
                useLabelAsPlaceholder = true,
                leadingIcon = {
                    Icon(
                        painter = rememberSymbolPainter(MiuixIcons.Symbol.Search),
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(start = 16.dp).size(18.dp),
                    )
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .overScrollVertical(onOffsetChanged = { scrollBehavior.state.overscrollOffset = it })
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                overscrollEffect = null,
                contentPadding = PaddingValues(
                    top = 4.dp,
                    bottom = paddingValues.calculateBottomPadding() + 8.dp,
                ),
            ) {
                if (groupedTags.isEmpty()) {
                    item(key = "empty") {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                                .padding(bottom = 12.dp),
                            insideMargin = PaddingValues(16.dp),
                        ) {
                            Text(
                                text = if (onlyModified) s.rawTagsEmptyModified else s.rawTagsEmptyMatched,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }

                groupedTags.forEach { (group, groupItems) ->
                    val isCollapsed = group in collapsedGroups
                    val groupModifiedCount = groupItems.count { it.key in modifiedKeys }
                    item(key = "header_$group") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    collapsedGroups = if (isCollapsed) {
                                        collapsedGroups - group
                                    } else {
                                        collapsedGroups + group
                                    }
                                }
                                .padding(horizontal = 28.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${if (isCollapsed) "▸" else "▾"} $group (${groupItems.size})",
                                style = MiuixTheme.textStyles.footnote1.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.weight(1f),
                            )
                            if (groupModifiedCount > 0) {
                                Text(
                                    text = s.rawTagsModifiedCount(groupModifiedCount),
                                    style = MiuixTheme.textStyles.footnote2.copy(fontFeatureSettings = "tnum"),
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                        }
                    }

                    if (!isCollapsed) {
                        item(key = "card_$group") {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp)
                                    .padding(bottom = 12.dp),
                            ) {
                                groupItems.forEach { tag ->
                                    val overrideVal = overrides[tag.key]
                                    val isRemoved = tag.key in removals
                                    val isModified = overrideVal != null || isRemoved

                                    val summaryText = when {
                                        isRemoved -> s.rawTagsMarkedRemoved(tag.displayValue)
                                        overrideVal != null -> "${tag.displayValue} → $overrideVal"
                                        else -> tag.displayValue
                                    }
                                    val titleColor = when {
                                        isModified -> BasicComponentDefaults.titleColor(
                                            color = MiuixTheme.colorScheme.primary,
                                        )
                                        !tag.isWritable -> BasicComponentDefaults.titleColor(
                                            color = MiuixTheme.colorScheme.disabledOnSurface,
                                        )
                                        else -> BasicComponentDefaults.titleColor()
                                    }
                                    val summaryColor = when {
                                        isRemoved -> BasicComponentDefaults.summaryColor(
                                            color = MiuixTheme.colorScheme.error,
                                        )
                                        overrideVal != null -> BasicComponentDefaults.summaryColor(
                                            color = MiuixTheme.colorScheme.primary,
                                        )
                                        else -> BasicComponentDefaults.summaryColor()
                                    }

                                    BasicComponent(
                                        title = tag.key,
                                        titleColor = titleColor,
                                        summary = summaryText,
                                        summaryColor = summaryColor,
                                        enabled = tag.isWritable,
                                        onClick = if (tag.isWritable) {
                                            {
                                                editValueInput = overrideVal ?: tag.rawValue
                                                editingTag = tag
                                            }
                                        } else {
                                            null
                                        },
                                        endActions = {
                                            if (!tag.isWritable) {
                                                Icon(
                                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Lock),
                                                    contentDescription = s.rawTagsReadOnly,
                                                    tint = MiuixTheme.colorScheme.disabledOnSurface,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            } else {
                                                Icon(
                                                    painter = rememberSymbolPainter(MiuixIcons.Symbol.Edit),
                                                    contentDescription = s.rawTagsEditField,
                                                    tint = if (isModified) {
                                                        MiuixTheme.colorScheme.primary
                                                    } else {
                                                        MiuixTheme.colorScheme.onSurfaceVariantActions
                                                    },
                                                    modifier = Modifier.size(16.dp),
                                                )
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
        }
    }

    val currentTag = editingTag
    val hasTagModification = currentTag != null && (currentTag.key in overrides || currentTag.key in removals)
    WindowDialog(
        show = currentTag != null,
        title = currentTag?.key ?: "",
        summary = currentTag?.let { s.rawTagsOriginalValue(it.rawValue) },
        onDismissRequest = { editingTag = null },
    ) {
        if (currentTag != null) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextField(
                    value = editValueInput,
                    onValueChange = { editValueInput = it },
                    label = s.rawTagsInputLabel,
                    textStyle = MiuixTheme.textStyles.main.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TextButton(
                        text = s.cancel,
                        onClick = { editingTag = null },
                        modifier = Modifier.weight(1f),
                    )
                    if (hasTagModification) {
                        TextButton(
                            text = s.restore,
                            onClick = {
                                onRevertTag(currentTag.key)
                                editingTag = null
                            },
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        TextButton(
                            text = s.delete,
                            onClick = {
                                onMarkRemoval(currentTag.key)
                                editingTag = null
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    TextButton(
                        text = s.apply,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            onSetOverride(currentTag.key, editValueInput)
                            editingTag = null
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
