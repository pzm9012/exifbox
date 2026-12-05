package com.fmyron.exifbox.ui.sheets

import com.fmyron.exifbox.i18n.strings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.window.WindowDialog

/** 离开照片编辑页且存在未保存修改时的确认弹窗。 */
@Composable
fun DiscardChangesDialog(
    show: Boolean,
    onCancel: () -> Unit,
    onDiscard: () -> Unit,
) {
    val s = strings()
    WindowDialog(
        show = show,
        title = s.discardDialogTitle,
        summary = s.discardDialogSummary,
        onDismissRequest = onCancel,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(
                text = s.cancel,
                onClick = onCancel,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = s.discardAction,
                onClick = onDiscard,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
