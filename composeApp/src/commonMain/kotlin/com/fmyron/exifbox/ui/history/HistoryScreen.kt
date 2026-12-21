package com.fmyron.exifbox.ui.history

import com.fmyron.exifbox.i18n.strings
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fmyron.exifbox.ui.components.BackNavigationIcon
import com.fmyron.exifbox.ui.components.BlurredTopBarBox
import com.fmyron.exifbox.ui.components.applyTopBarBackdrop
import com.fmyron.exifbox.ui.components.rememberTopBarBackdrop
import com.fmyron.exifbox.ui.components.responsiveHorizontalContentPadding
import com.fmyron.exifbox.ui.components.topBarContainerColor
import com.fmyron.exifbox.ui.workbench.HistoryBatchFactory
import com.fmyron.exifbox.ui.workbench.HistoryBatchSummary
import com.fmyron.exifbox.ui.theme.AppCard
import com.fmyron.exifbox.ui.theme.AppClearIcon
import com.fmyron.exifbox.ui.theme.AppDialogAction
import com.fmyron.exifbox.ui.theme.AppIconButton
import com.fmyron.exifbox.ui.theme.AppTextButton
import com.fmyron.exifbox.ui.theme.AppScaffold
import com.fmyron.exifbox.ui.theme.AppTopAppBar
import com.fmyron.exifbox.ui.theme.AppWindowDialog
import com.fmyron.exifbox.ui.theme.appCardHorizontalPadding
import com.fmyron.exifbox.ui.theme.AppUndoIcon
import com.fmyron.exifbox.ui.theme.appOverScrollVertical
import com.fmyron.exifbox.ui.theme.rememberAppOverscrollEffect
import com.fmyron.exifbox.ui.theme.rememberAppScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 撤销修改页面：展示本地记录的原图修改批次，支持一键还原修改前的元数据快照。
 */
@Composable
fun HistoryScreen(
    batches: List<HistoryBatchSummary>,
    onRestoreBatch: (HistoryBatchSummary) -> Unit,
    onClearHistory: () -> Unit = {},
    onBack: () -> Unit,
    isProcessing: Boolean = false,
    /** 历史读写/撤销结果提示；历史页看不到编辑页的状态栏，必须在这里显示。 */
    notice: String? = null,
) {
    val s = strings()
    val scrollBehavior = rememberAppScrollBehavior()
    val backdrop = rememberTopBarBackdrop()
    var showClearConfirm by remember { mutableStateOf(false) }
    val canClear = !isProcessing && batches.isNotEmpty()

    AppScaffold(
        topBar = {
            BlurredTopBarBox(backdrop = backdrop) {
                AppTopAppBar(
                    title = s.historyTitle,
                    largeTitle = s.historyTitle,
                    color = topBarContainerColor(backdrop),
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    navigationIcon = { BackNavigationIcon(onBack) },
                    actions = {
                        AppIconButton(
                            onClick = { showClearConfirm = true },
                            enabled = canClear,
                        ) {
                            AppClearIcon(
                                contentDescription = s.historyClearButton,
                                tint = if (canClear) {
                                    MiuixTheme.colorScheme.onSurface
                                } else {
                                    MiuixTheme.colorScheme.disabledOnSurface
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
                    bottom = paddingValues.calculateBottomPadding() + 8.dp,
                ),
            ) {
                notice?.takeIf { it.isNotBlank() }?.let { text ->
                    item(key = "history-notice") {
                        AppCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = appCardHorizontalPadding())
                                .padding(bottom = 12.dp),
                            insideMargin = PaddingValues(16.dp),
                        ) {
                            Text(
                                text = text,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
                if (batches.isEmpty()) {
                    item {
                        AppCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = appCardHorizontalPadding())
                                .padding(bottom = 12.dp),
                            insideMargin = PaddingValues(16.dp),
                        ) {
                            Text(
                                text = s.historyEmptyMessage,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                } else {
                    items(batches, key = { it.batchId }) { batch ->
                        val blockingBatch = if (batch.reverted) {
                            null
                        } else {
                            HistoryBatchFactory.blockingNewerBatch(batches, batch)
                        }
                        AppCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = appCardHorizontalPadding())
                                .padding(bottom = 12.dp),
                            insideMargin = PaddingValues(16.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = batch.title,
                                            modifier = Modifier.weight(1f, fill = false),
                                            style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Medium),
                                            color = MiuixTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (!batch.badgeLabel.isNullOrBlank()) {
                                            Text(
                                                text = batch.badgeLabel,
                                                style = MiuixTheme.textStyles.footnote2,
                                                color = MiuixTheme.colorScheme.onSecondaryContainer,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(MiuixTheme.colorScheme.secondaryContainer)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = s.historyBatchSummary(
                                            timestampLabel = batch.timestampLabel,
                                            photoCount = batch.photoCount,
                                            reverted = batch.reverted,
                                            partiallyReverted = batch.partiallyReverted,
                                            restoredCount = batch.restoredAssetIds.size,
                                        ),
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (blockingBatch != null) {
                                        Text(
                                            text = s.historyBatchBlockedHint(blockingBatch.title),
                                            style = MiuixTheme.textStyles.footnote2,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                if (!batch.reverted) {
                                    AppTextButton(
                                        text = s.historyUndoButton,
                                        enabled = !isProcessing && blockingBatch == null,
                                        minWidth = 64.dp,
                                        onClick = { onRestoreBatch(batch) },
                                    )
                                } else {
                                    AppUndoIcon(
                                        contentDescription = s.historyRevertedContentDescription,
                                        tint = MiuixTheme.colorScheme.disabledOnSurface,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    AppWindowDialog(
        show = showClearConfirm,
        title = s.historyClearConfirmTitle,
        onDismissRequest = { showClearConfirm = false },
        negativeAction = AppDialogAction(
            text = s.cancel,
            onClick = { showClearConfirm = false },
        ),
        positiveAction = AppDialogAction(
            text = s.historyClearButton,
            primary = true,
            onClick = {
                showClearConfirm = false
                onClearHistory()
            },
        ),
    )
}
