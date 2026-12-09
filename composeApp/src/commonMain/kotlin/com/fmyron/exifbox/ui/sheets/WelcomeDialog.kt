package com.fmyron.exifbox.ui.sheets

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import com.fmyron.exifbox.i18n.strings
import com.fmyron.exifbox.ui.theme.AppDialogAction
import com.fmyron.exifbox.ui.theme.AppWindowDialog
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 首次启动欢迎弹窗（正文左对齐）。 */
@Composable
fun WelcomeDialog(
    show: Boolean,
    useIosMessage: Boolean = false,
    onDismiss: () -> Unit,
) {
    val s = strings()
    var dialogVisible by remember { mutableStateOf(false) }
    LaunchedEffect(show) {
        if (show) {
            withFrameNanos { }
        }
        dialogVisible = show
    }

    AppWindowDialog(
        show = dialogVisible,
        title = s.welcomeDialogTitle,
        onDismissRequest = {
            if (dialogVisible) onDismiss()
        },
        positiveAction = AppDialogAction(
            text = s.welcomeDialogConfirm,
            primary = true,
            onClick = onDismiss,
        ),
    ) {
        Text(
            text = if (useIosMessage) s.welcomeDialogMessageIos else s.welcomeDialogMessage,
            style = MiuixTheme.textStyles.body1,
            color = MiuixTheme.colorScheme.onSurface,
            textAlign = TextAlign.Start,
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        )
    }
}
