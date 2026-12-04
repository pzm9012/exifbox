package com.fmyron.exifbox.ui.sheets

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
    WindowDialog(
        show = show,
        title = "提示",
        summary = "照片信息已修改，确定放弃？",
        onDismissRequest = onCancel,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(
                text = "取消",
                onClick = onCancel,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = "放弃",
                onClick = onDiscard,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
