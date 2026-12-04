package com.fmyron.exifbox.ui.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

/** 离开照片编辑页且存在未保存修改时的确认弹窗。 */
@Composable
fun DiscardChangesDialog(
    show: Boolean,
    onCancel: () -> Unit,
    onDiscard: () -> Unit,
) {
    WindowDialog(
        show = show,
        title = "提示",
        onDismissRequest = onCancel,
    ) {
        Text(
            text = "照片信息已修改，确定放弃？",
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.padding(bottom = 16.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                onClick = onCancel,
                colors = ButtonDefaults.buttonColors(
                    color = MiuixTheme.colorScheme.surfaceVariant,
                    contentColor = MiuixTheme.colorScheme.onSurface,
                ),
                modifier = Modifier.weight(1f),
            ) {
                Text(text = "取消")
            }
            Button(
                onClick = onDiscard,
                colors = ButtonDefaults.buttonColors(
                    color = MiuixTheme.colorScheme.surfaceVariant,
                    contentColor = MiuixTheme.colorScheme.onSurface,
                ),
                modifier = Modifier.weight(1f),
            ) {
                Text(text = "放弃")
            }
        }
    }
}
