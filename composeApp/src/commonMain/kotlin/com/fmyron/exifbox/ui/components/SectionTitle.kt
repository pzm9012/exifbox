package com.fmyron.exifbox.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.SmallTitle

/**
 * 列表分组标题。Miuix SmallTitle 默认左右 28dp，而页面内容边距通常是
 * 12dp（LazyColumn）+ 16dp（卡片内文字）= 28dp；这里把标题左侧对齐到卡片文字。
 */
@Composable
fun SectionTitle(text: String) {
    SmallTitle(
        text = text,
        insideMargin = PaddingValues(start = 16.dp, top = 8.dp, bottom = 8.dp),
    )
}
