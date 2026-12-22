package com.fmyron.exifbox.ui.about

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import com.fmyron.exifbox.i18n.strings
import com.fmyron.exifbox.resources.Res
import com.fmyron.exifbox.ui.components.BackNavigationIcon
import com.fmyron.exifbox.ui.components.BlurredTopBarBox
import com.fmyron.exifbox.ui.components.applyTopBarBackdrop
import com.fmyron.exifbox.ui.components.rememberTopBarBackdrop
import com.fmyron.exifbox.ui.components.responsiveHorizontalContentPadding
import com.fmyron.exifbox.ui.components.topBarContainerColor
import com.fmyron.exifbox.ui.theme.AppCard
import com.fmyron.exifbox.ui.theme.AppScaffold
import com.fmyron.exifbox.ui.theme.AppSmallTitle
import com.fmyron.exifbox.ui.theme.AppTopAppBar
import com.fmyron.exifbox.ui.theme.appCardHorizontalPadding
import com.fmyron.exifbox.ui.theme.appOverScrollVertical
import com.fmyron.exifbox.ui.theme.rememberAppOverscrollEffect
import com.fmyron.exifbox.ui.theme.rememberAppScrollBehavior
import kotlinx.coroutines.CancellationException
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val licenseFiles = listOf(
    "NOTICE",
    "THIRD_PARTY_NOTICES.md",
    "LICENSE",
    "MaterialKolor-MIT.txt",
    "Skia-BSD-3-Clause.txt",
)

private data class LicenseDocument(val fileName: String, val text: String?)

@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val s = strings()
    val scrollBehavior = rememberAppScrollBehavior()
    val backdrop = rememberTopBarBackdrop()
    val documents by produceState<List<LicenseDocument>?>(initialValue = null) {
        value = licenseFiles.map { name ->
            val text = try {
                Res.readBytes("files/licenses/$name").decodeToString()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            LicenseDocument(name, text)
        }
    }
    AppScaffold(
        topBar = {
            BlurredTopBarBox(backdrop = backdrop) {
                AppTopAppBar(
                    title = s.aboutOpenSourceLicenses,
                    largeTitle = s.aboutOpenSourceLicenses,
                    color = topBarContainerColor(backdrop),
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    navigationIcon = { BackNavigationIcon(onBack) },
                )
            }
        },
    ) { paddingValues ->
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize().applyTopBarBackdrop(backdrop),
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
                val loaded = documents
                if (loaded == null) {
                    item {
                        Text(
                            text = s.licensesLoading,
                            modifier = Modifier.padding(horizontal = appCardHorizontalPadding()),
                        )
                    }
                } else {
                    items(loaded, key = { it.fileName }) { doc ->
                        AppSmallTitle(text = doc.fileName)
                        AppCard(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = appCardHorizontalPadding())
                                .padding(bottom = 12.dp),
                            insideMargin = PaddingValues(16.dp),
                        ) {
                            Text(
                                text = doc.text ?: s.licensesLoadFailed,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}
