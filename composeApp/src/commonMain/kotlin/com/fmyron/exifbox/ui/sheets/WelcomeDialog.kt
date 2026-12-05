package com.fmyron.exifbox.ui.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.fmyron.exifbox.i18n.strings
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

/** 首次启动欢迎弹窗（正文左对齐）。 */
@Composable
fun WelcomeDialog(
    show: Boolean,
    useIosMessage: Boolean = false,
    onDismiss: () -> Unit,
) {
    val s = strings()
    // Miuix WindowDialog 在首帧直接传入 show=true 时可能错过初始展示过渡；
    // 等主窗口完成首帧挂载后再由 false -> true 触发，确保冷启动首次弹出稳定生效。
    var dialogVisible by remember { mutableStateOf(false) }
    LaunchedEffect(show) {
        if (show) {
            withFrameNanos { }
        }
        dialogVisible = show
    }

    WindowDialog(
        show = dialogVisible,
        title = s.welcomeDialogTitle,
        onDismissRequest = {
            if (dialogVisible) onDismiss()
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = if (useIosMessage) s.welcomeDialogMessageIos else s.welcomeDialogMessage,
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.onSurface,
                textAlign = TextAlign.Start,
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                text = s.welcomeDialogConfirm,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
