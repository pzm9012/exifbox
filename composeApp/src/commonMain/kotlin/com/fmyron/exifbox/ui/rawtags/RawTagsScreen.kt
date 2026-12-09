package com.fmyron.exifbox.ui.rawtags

import com.fmyron.exifbox.i18n.strings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.BoxWithConstraints
import com.fmyron.exifbox.domain.RawMetadataTag
import com.fmyron.exifbox.ui.components.BackNavigationIcon
import com.fmyron.exifbox.ui.components.BlurredTopBarBox
import com.fmyron.exifbox.ui.components.applyTopBarBackdrop
import com.fmyron.exifbox.ui.components.rememberTopBarBackdrop
import com.fmyron.exifbox.ui.components.responsiveHorizontalContentPadding
import com.fmyron.exifbox.ui.components.topBarContainerColor
import com.fmyron.exifbox.ui.theme.AppBasicComponent
import com.fmyron.exifbox.ui.theme.AppCard
import com.fmyron.exifbox.ui.theme.AppCardListGroup
import com.fmyron.exifbox.ui.theme.AppDialogAction
import com.fmyron.exifbox.ui.theme.AppSearchIcon
import com.fmyron.exifbox.ui.theme.appCardHorizontalPadding
import com.fmyron.exifbox.ui.theme.AppIconButton
import com.fmyron.exifbox.ui.theme.AppTextButton
import com.fmyron.exifbox.ui.theme.AppTextField
import com.fmyron.exifbox.ui.theme.AppScaffold
import com.fmyron.exifbox.ui.theme.AppTopAppBar
import com.fmyron.exifbox.ui.theme.AppWindowDialog
import com.fmyron.exifbox.ui.theme.AppEditIcon
import com.fmyron.exifbox.ui.theme.AppFilterIcon
import com.fmyron.exifbox.ui.theme.AppLockIcon
import com.fmyron.exifbox.ui.theme.appOverScrollVertical
import com.fmyron.exifbox.ui.theme.rememberAppOverscrollEffect
import com.fmyron.exifbox.ui.theme.rememberAppScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme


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

    val scrollBehavior = rememberAppScrollBehavior()
    val backdrop = rememberTopBarBackdrop()

    AppScaffold(
        topBar = {
            BlurredTopBarBox(backdrop = backdrop) {
                AppTopAppBar(
                    title = s.rawTagsTitle,
                    largeTitle = s.rawTagsTitle,
                    color = topBarContainerColor(backdrop),
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                navigationIcon = { BackNavigationIcon(onBack) },
                actions = {
                    AppIconButton(onClick = { onlyModified = !onlyModified }) {
                        AppFilterIcon(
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
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .applyTopBarBackdrop(backdrop),
        ) {
        val (contentStart, contentEnd) = responsiveHorizontalContentPadding(paddingValues, maxWidth)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = paddingValues.calculateTopPadding()),
        ) {
            AppTextField(
                value = query,
                onValueChange = { query = it },
                label = s.rawTagsSearchLabel,
                useLabelAsPlaceholder = true,
                leadingIcon = {
                    AppSearchIcon(
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(start = 16.dp).size(18.dp),
                    )
                },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = contentStart + 12.dp,
                        end = contentEnd + 12.dp,
                        top = 8.dp,
                        bottom = 4.dp,
                    ),
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .appOverScrollVertical(scrollBehavior)
                    .nestedScroll(scrollBehavior.nestedScrollConnection),
                overscrollEffect = rememberAppOverscrollEffect(),
                contentPadding = PaddingValues(
                    start = contentStart,
                    end = contentEnd,
                    top = 4.dp,
                    bottom = paddingValues.calculateBottomPadding() + 8.dp,
                ),
            ) {
                if (groupedTags.isEmpty()) {
                    item(key = "empty") {
                        AppCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = appCardHorizontalPadding())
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
                            AppCardListGroup(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = appCardHorizontalPadding())
                                    .padding(bottom = 12.dp),
                            ) {
                                groupItems.forEach { tag ->
                                    item {
                                    val overrideVal = overrides[tag.key]
                                    val isRemoved = tag.key in removals
                                    val isModified = overrideVal != null || isRemoved

                                    val summaryText = when {
                                        isRemoved -> s.rawTagsMarkedRemoved(tag.displayValue)
                                        overrideVal != null -> "${tag.displayValue} → $overrideVal"
                                        else -> tag.displayValue
                                    }
                                    val titleColor = when {
                                        isModified -> MiuixTheme.colorScheme.primary
                                        !tag.isWritable -> MiuixTheme.colorScheme.disabledOnSurface
                                        else -> null
                                    }
                                    val summaryColor = when {
                                        isRemoved -> MiuixTheme.colorScheme.error
                                        overrideVal != null -> MiuixTheme.colorScheme.primary
                                        else -> null
                                    }

                                    AppBasicComponent(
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
                                                AppLockIcon(
                                                    contentDescription = s.rawTagsReadOnly,
                                                    tint = MiuixTheme.colorScheme.disabledOnSurface,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            } else {
                                                AppEditIcon(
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
    }

    val currentTag = editingTag
    val hasTagModification = currentTag != null && (currentTag.key in overrides || currentTag.key in removals)
    AppWindowDialog(
        show = currentTag != null,
        title = currentTag?.key ?: "",
        summary = currentTag?.let { s.rawTagsOriginalValue(it.rawValue) },
        onDismissRequest = { editingTag = null },
        negativeAction = AppDialogAction(text = s.cancel, onClick = { editingTag = null }),
        neutralAction = currentTag?.let { tag ->
            if (hasTagModification) {
                AppDialogAction(
                    text = s.restore,
                    onClick = {
                        onRevertTag(tag.key)
                        editingTag = null
                    },
                )
            } else {
                AppDialogAction(
                    text = s.delete,
                    onClick = {
                        onMarkRemoval(tag.key)
                        editingTag = null
                    },
                )
            }
        },
        positiveAction = currentTag?.let { tag ->
            AppDialogAction(
                text = s.apply,
                primary = true,
                onClick = {
                    onSetOverride(tag.key, editValueInput)
                    editingTag = null
                },
            )
        },
    ) {
        if (currentTag != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
            ) {
                AppTextField(
                    value = editValueInput,
                    onValueChange = { editValueInput = it },
                    label = s.rawTagsInputLabel,
                    textStyle = MiuixTheme.textStyles.main.copy(fontFeatureSettings = "tnum"),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
