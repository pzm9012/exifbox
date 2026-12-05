package com.fmyron.exifbox.ui.sheets

import androidx.compose.runtime.Composable
import com.fmyron.exifbox.i18n.strings
import com.fmyron.exifbox.ui.theme.AppDialogAction
import com.fmyron.exifbox.ui.theme.AppWindowDialog

/** 离开照片编辑页且存在未保存修改时的确认弹窗。 */
@Composable
fun DiscardChangesDialog(
    show: Boolean,
    onCancel: () -> Unit,
    onDiscard: () -> Unit,
) {
    val s = strings()
    AppWindowDialog(
        show = show,
        title = s.discardDialogTitle,
        summary = s.discardDialogSummary,
        onDismissRequest = onCancel,
        negativeAction = AppDialogAction(text = s.cancel, onClick = onCancel),
        positiveAction = AppDialogAction(text = s.discardAction, onClick = onDiscard),
    )
}
