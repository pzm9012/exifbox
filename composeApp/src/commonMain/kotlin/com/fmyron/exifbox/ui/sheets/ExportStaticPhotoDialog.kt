package com.fmyron.exifbox.ui.sheets

import androidx.compose.runtime.Composable
import com.fmyron.exifbox.i18n.strings
import com.fmyron.exifbox.ui.theme.AppDialogAction
import com.fmyron.exifbox.ui.theme.AppWindowDialog

/** 将动态照片无损导出为新静态照片前的确认弹窗。 */
@Composable
fun ExportStaticPhotoDialog(
    show: Boolean,
    hasPendingChanges: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    val s = strings()
    AppWindowDialog(
        show = show,
        title = s.exportStaticDialogTitle,
        summary = if (hasPendingChanges) {
            s.exportStaticDialogPendingChangesSummary
        } else {
            s.exportStaticDialogSummary
        },
        onDismissRequest = onCancel,
        negativeAction = AppDialogAction(text = s.cancel, onClick = onCancel),
        positiveAction = AppDialogAction(
            text = s.exportStaticConfirmAction,
            primary = true,
            onClick = onConfirm,
        ),
    )
}
