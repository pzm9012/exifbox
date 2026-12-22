package com.fmyron.exifbox.ui.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fmyron.exifbox.app.AppInfo
import com.fmyron.exifbox.i18n.strings
import com.fmyron.exifbox.ui.components.BackNavigationIcon
import com.fmyron.exifbox.ui.components.BlurredTopBarBox
import com.fmyron.exifbox.ui.components.ExifBoxAppIcon
import com.fmyron.exifbox.ui.components.applyTopBarBackdrop
import com.fmyron.exifbox.ui.components.rememberTopBarBackdrop
import com.fmyron.exifbox.ui.components.responsiveHorizontalContentPadding
import com.fmyron.exifbox.ui.components.topBarContainerColor
import com.fmyron.exifbox.ui.theme.AppArrowPreference
import com.fmyron.exifbox.ui.theme.AppCard
import com.fmyron.exifbox.ui.theme.AppCardListGroup
import com.fmyron.exifbox.ui.theme.AppPreferenceEndValueText
import com.fmyron.exifbox.ui.theme.appCardHorizontalPadding
import com.fmyron.exifbox.ui.theme.AppScaffold
import com.fmyron.exifbox.ui.theme.AppSmallTitle
import com.fmyron.exifbox.ui.theme.AppTopAppBar
import com.fmyron.exifbox.ui.theme.appOverScrollVertical
import com.fmyron.exifbox.ui.theme.rememberAppOverscrollEffect
import com.fmyron.exifbox.ui.theme.rememberAppScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 关于页：展示应用图标、名称与版本、本地处理说明与作者信息。
 */
@Composable
fun AboutScreen(
    appVersion: String,
    onBack: () -> Unit,
    onOpenLicenses: () -> Unit,
) {
    val s = strings()
    val uriHandler = LocalUriHandler.current
    val scrollBehavior = rememberAppScrollBehavior()
    val backdrop = rememberTopBarBackdrop()

    AppScaffold(
        topBar = {
            BlurredTopBarBox(backdrop = backdrop) {
                AppTopAppBar(
                    title = s.about,
                    largeTitle = s.about,
                    color = topBarContainerColor(backdrop),
                    backdrop = backdrop,
                    scrollBehavior = scrollBehavior,
                    navigationIcon = { BackNavigationIcon(onBack) },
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
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp, bottom = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ExifBoxAppIcon(
                            modifier = Modifier.size(84.dp),
                            cornerRadius = 20.dp,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = AppInfo.NAME,
                            style = MiuixTheme.textStyles.title3,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = s.aboutVersion(appVersion),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }

                item {
                    AppCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = appCardHorizontalPadding())
                            .padding(bottom = 12.dp),
                        insideMargin = PaddingValues(16.dp),
                    ) {
                        Text(
                            text = s.aboutDescription,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }

                item {
                    AppSmallTitle(text = s.aboutSectionLicenses)
                    AppCardListGroup(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = appCardHorizontalPadding())
                            .padding(bottom = 12.dp),
                    ) {
                        item {
                            AppArrowPreference(
                                title = s.aboutOpenSourceLicenses,
                                onClick = onOpenLicenses,
                            )
                        }
                    }
                }

                item {
                    AppSmallTitle(text = s.aboutSectionAuthor)
                    AppCardListGroup(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = appCardHorizontalPadding())
                            .padding(bottom = 12.dp),
                    ) {
                        item {
                            AppArrowPreference(
                                title = AppInfo.AUTHOR_NAME,
                                summary = AppInfo.AUTHOR_HANDLE,
                                endActions = {
                                    AppPreferenceEndValueText(text = AppInfo.AUTHOR_GITHUB_LABEL)
                                },
                                onClick = {
                                    try { uriHandler.openUri(AppInfo.AUTHOR_GITHUB_URL) } catch (_: Throwable) {}
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
