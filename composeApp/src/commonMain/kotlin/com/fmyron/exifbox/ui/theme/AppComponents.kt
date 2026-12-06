package com.fmyron.exifbox.ui.theme

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarDefaults as MaterialTopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior as MaterialTopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fmyron.exifbox.platform.isCouiMaterialSupported
import com.fmyron.exifbox.ui.components.AppBackdrop
import com.fmyron.exifbox.ui.components.LocalEnableTopBarBlur
import io.github.suqi8.coui.kmp.basic.BasicComponent as CouiBasicComponent
import io.github.suqi8.coui.kmp.basic.BasicComponentDefaults as CouiBasicComponentDefaults
import io.github.suqi8.coui.kmp.basic.Button as CouiButton
import io.github.suqi8.coui.kmp.basic.ButtonDefaults as CouiButtonDefaults
import io.github.suqi8.coui.kmp.basic.COUIScrollBehavior
import io.github.suqi8.coui.kmp.basic.Card as CouiCard
import io.github.suqi8.coui.kmp.basic.CardDefaults as CouiCardDefaults
import io.github.suqi8.coui.kmp.basic.CardListGroup as CouiCardListGroup
import io.github.suqi8.coui.kmp.basic.HorizontalDivider as CouiHorizontalDivider
import io.github.suqi8.coui.kmp.basic.Icon as CouiIcon
import io.github.suqi8.coui.kmp.basic.InfiniteProgressIndicator as CouiInfiniteProgressIndicator
import io.github.suqi8.coui.kmp.basic.LinearProgressIndicator as CouiLinearProgressIndicator
import io.github.suqi8.coui.kmp.basic.NumberPicker as CouiNumberPicker
import io.github.suqi8.coui.kmp.basic.Surface as CouiSurface
import io.github.suqi8.coui.kmp.basic.TextField as CouiTextField
import io.github.suqi8.coui.kmp.basic.glowScrollOffsetPx
import io.github.suqi8.coui.kmp.blur.TopAppBarGlow
import io.github.suqi8.coui.kmp.icon.COUIIcons
import io.github.suqi8.coui.kmp.icon.basic.Check as CouiCheckIcon
import io.github.suqi8.coui.kmp.icon.basic.More as CouiMoreIcon
import io.github.suqi8.coui.kmp.icon.basic.Search as CouiSearchIcon
import io.github.suqi8.coui.kmp.layout.DialogButtonBar as CouiDialogButtonBar
import io.github.suqi8.coui.kmp.layout.DialogButtonBarAction as CouiDialogButtonBarAction
import io.github.suqi8.coui.kmp.preference.RadioButtonPreference as CouiRadioButtonPreference
import io.github.suqi8.coui.kmp.basic.DropdownEntry as CouiDropdownEntry
import io.github.suqi8.coui.kmp.basic.DropdownItem as CouiDropdownItem
import io.github.suqi8.coui.kmp.basic.IconButton as CouiIconButton
import io.github.suqi8.coui.kmp.basic.IconButtonDefaults as CouiIconButtonDefaults
import io.github.suqi8.coui.kmp.basic.ToolbarTextButton as CouiToolbarTextButton
import io.github.suqi8.coui.kmp.basic.Scaffold as CouiScaffold
import io.github.suqi8.coui.kmp.basic.ScrollBehavior as CouiScrollBehavior
import io.github.suqi8.coui.kmp.basic.SmallTitle as CouiSmallTitle
import io.github.suqi8.coui.kmp.basic.SmallTopAppBar as CouiSmallTopAppBar
import io.github.suqi8.coui.kmp.basic.TextButton as CouiTextButton
import io.github.suqi8.coui.kmp.basic.TopAppBar as CouiTopAppBar
import io.github.suqi8.coui.kmp.menu.OverlayIconDropdownMenu as CouiOverlayIconDropdownMenu
import io.github.suqi8.coui.kmp.preference.ArrowPreference as CouiArrowPreference
import io.github.suqi8.coui.kmp.preference.CheckboxPreference as CouiCheckboxPreference
import io.github.suqi8.coui.kmp.preference.OverlayDropdownPreference as CouiOverlayDropdownPreference
import io.github.suqi8.coui.kmp.preference.SwitchPreference as CouiSwitchPreference
import io.github.suqi8.coui.kmp.utils.overScrollVertical as couiOverScrollVertical
import io.github.suqi8.coui.kmp.window.WindowDialog as CouiWindowDialog
import top.yukonga.miuix.kmp.basic.BasicComponent as MiuixBasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults as MiuixBasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults as MiuixCardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider as MiuixHorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator as MiuixInfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator as MiuixLinearProgressIndicator
import top.yukonga.miuix.kmp.basic.NumberPicker as MiuixNumberPicker
import top.yukonga.miuix.kmp.basic.Surface as MiuixSurface
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More as MiuixMoreSymbol
import top.yukonga.miuix.kmp.icon.symbol.Ok as MiuixOkSymbol
import top.yukonga.miuix.kmp.icon.symbol.Clear as MiuixClearSymbol
import top.yukonga.miuix.kmp.icon.symbol.Edit as MiuixEditSymbol
import top.yukonga.miuix.kmp.icon.symbol.Filter as MiuixFilterSymbol
import top.yukonga.miuix.kmp.icon.symbol.Lock as MiuixLockSymbol
import top.yukonga.miuix.kmp.icon.symbol.Redo as MiuixRedoSymbol
import top.yukonga.miuix.kmp.icon.symbol.Save as MiuixSaveSymbol
import top.yukonga.miuix.kmp.icon.symbol.Search as MiuixSearchSymbol
import top.yukonga.miuix.kmp.icon.symbol.Undo as MiuixUndoSymbol
import top.yukonga.miuix.kmp.icon.symbol.WorldClock as MiuixWorldClockSymbol
import top.yukonga.miuix.kmp.preference.RadioButtonPreference as MiuixRadioButtonPreference
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.basic.DropdownEntry as MiuixDropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem as MiuixDropdownItem
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior as MiuixScrollBehaviorType
import top.yukonga.miuix.kmp.basic.SmallTitle as MiuixSmallTitle
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.basic.TopAppBar as MiuixTopAppBar
import top.yukonga.miuix.kmp.menu.OverlayIconDropdownMenu as MiuixOverlayIconDropdownMenu
import top.yukonga.miuix.kmp.preference.ArrowPreference as MiuixArrowPreference
import top.yukonga.miuix.kmp.preference.CheckboxPreference as MiuixCheckboxPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference as MiuixOverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference as MiuixSwitchPreference
import top.yukonga.miuix.kmp.utils.overScrollVertical as miuixOverScrollVertical
import top.yukonga.miuix.kmp.window.WindowDialog as MiuixWindowDialog

/**
 * 主题自适应顶栏滚动行为包装器：
 * - COUI 模式下使用 [COUIScrollBehavior]；
 * - Miuix 模式下使用 [MiuixScrollBehavior]。
 */
sealed interface AppScrollBehavior {
    val nestedScrollConnection: NestedScrollConnection

    class Coui(val delegate: CouiScrollBehavior) : AppScrollBehavior {
        override val nestedScrollConnection: NestedScrollConnection
            get() = delegate.nestedScrollConnection
    }

    @OptIn(ExperimentalMaterial3Api::class)
    class Material(val delegate: MaterialTopAppBarScrollBehavior) : AppScrollBehavior {
        override val nestedScrollConnection: NestedScrollConnection
            get() = delegate.nestedScrollConnection
    }

    class Miuix(val delegate: MiuixScrollBehaviorType) : AppScrollBehavior {
        override val nestedScrollConnection: NestedScrollConnection
            get() = delegate.nestedScrollConnection
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberAppScrollBehavior(expandable: Boolean = true): AppScrollBehavior {
    val style = LocalThemeStyle.current
    return when {
        style.isMaterial -> AppScrollBehavior.Material(
            if (expandable) {
                MaterialTopAppBarDefaults.exitUntilCollapsedScrollBehavior()
            } else {
                MaterialTopAppBarDefaults.pinnedScrollBehavior()
            },
        )
        style.isCoui -> AppScrollBehavior.Coui(COUIScrollBehavior())
        else -> AppScrollBehavior.Miuix(MiuixScrollBehavior())
    }
}

/** 主题自适应纵向回弹滚动：Material 走平台默认滚动反馈，COUI 走原生 COUI overscroll，Miuix 同步顶栏 overscrollOffset。 */
@Composable
fun Modifier.appOverScrollVertical(scrollBehavior: AppScrollBehavior? = null): Modifier {
    val style = LocalThemeStyle.current
    return when {
        style.isMaterial -> this
        style.isCoui -> this.couiOverScrollVertical()
        else -> {
            val miuixBehavior = (scrollBehavior as? AppScrollBehavior.Miuix)?.delegate
            if (miuixBehavior != null) {
                this.miuixOverScrollVertical(onOffsetChanged = { miuixBehavior.state.overscrollOffset = it })
            } else {
                this.miuixOverScrollVertical()
            }
        }
    }
}

/** 主题自适应列表 overscrollEffect：Material 启用系统拉伸形变，Miuix/COUI 交由 appOverScrollVertical 处理。 */
@Composable
fun rememberAppOverscrollEffect(): OverscrollEffect? =
    if (LocalThemeStyle.current.isMaterial) rememberOverscrollEffect() else null

/**
 * 主题自适应 Scaffold：
 * - COUI 模式下挂载真实 [CouiScaffold]，为 COUI 的 OverlayDropdownPreference / OverlayIconDropdownMenu
 *   提供原生 PopupHost、DialogHost 与材质模糊上下文；
 * - Miuix 模式下挂载 [MiuixScaffold]。
 */
@Composable
fun AppScaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppScaffold(
            modifier = modifier,
            topBar = topBar,
            bottomBar = bottomBar,
            content = content,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        CouiScaffold(
            modifier = modifier,
            topBar = topBar,
            bottomBar = bottomBar,
            content = content,
        )
    } else {
        MiuixScaffold(
            modifier = modifier,
            topBar = topBar,
            bottomBar = bottomBar,
            content = content,
        )
    }
}

/**
 * 主题自适应顶栏：
 * - COUI 模式下根据 [expandable] 选择原生 [CouiTopAppBar] 或 [CouiSmallTopAppBar]，匹配 COUI 默认字号与布局；
 * - Miuix 模式下使用 [MiuixTopAppBar]。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    largeTitle: String? = null,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    scrollBehavior: AppScrollBehavior? = null,
    expandable: Boolean = true,
    backdrop: AppBackdrop? = null,
) {
    if (LocalThemeStyle.current.isMaterial) {
        val materialBehavior = (scrollBehavior as? AppScrollBehavior.Material)?.delegate
        MaterialAppTopAppBar(
            title = title,
            modifier = modifier,
            largeTitle = largeTitle,
            navigationIcon = navigationIcon,
            actions = actions,
            scrollBehavior = materialBehavior,
            expandable = expandable,
            hasBlur = backdrop != null,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        val couiBehavior = (scrollBehavior as? AppScrollBehavior.Coui)?.delegate
        val couiBackdrop = backdrop as? AppBackdrop.Coui
        // COUI 17 的「凝光」材质：顶栏内部自绘 backdrop 模糊 + 渐变底色，
        // 而不是像 Miuix 那样在顶栏下面铺一层 textureBlur。
        // 捕获层已铺不透明页面底色，浅色与深色方案均可启用凝光。
        val isDark = io.github.suqi8.coui.kmp.theme.COUITheme.colorScheme.isDark
        val glowOffset = if (couiBehavior != null) {
            couiBehavior.glowScrollOffsetPx()
        } else {
            with(LocalDensity.current) { 30.dp.toPx() }
        }
        val glow: (@Composable BoxScope.() -> Unit)? =
            if (couiBackdrop != null) {
                {
                    TopAppBarGlow(
                        backdrop = couiBackdrop.delegate,
                        scrollOffsetPx = glowOffset,
                        isDark = isDark,
                        // 底色必须取页面色（浅色 #F0F1F2 / 深色 #000）；取 surface 会在浅色下变成白条、与灰页面割裂。
                        baseColor = io.github.suqi8.coui.kmp.theme.COUITheme.colorScheme.backgroundWithCard,
                        enabled = true,
                    )
                }
            } else {
                null
            }
        // 没有凝光（深色方案 / 关闭毛玻璃 / 不支持 shader）时用实心顶栏；
        // 深色取 backgroundWithCard（#000）而不是 surface（#1E1E1E），与页面底色一致，避免顶栏割裂。
        val barColor = if (glow == null && backdrop != null) {
            io.github.suqi8.coui.kmp.theme.COUITheme.colorScheme.backgroundWithCard
        } else {
            color
        }
        if (expandable) {
            CouiTopAppBar(
                title = title,
                modifier = modifier,
                color = barColor,
                largeTitle = largeTitle ?: title,
                navigationIcon = navigationIcon,
                actions = actions,
                scrollBehavior = couiBehavior,
                glow = glow,
            )
        } else {
            CouiSmallTopAppBar(
                title = title,
                modifier = modifier,
                color = barColor,
                navigationIcon = navigationIcon,
                actions = actions,
                scrollBehavior = couiBehavior,
                glow = glow,
            )
        }
    } else {
        val miuixBehavior = (scrollBehavior as? AppScrollBehavior.Miuix)?.delegate
        MiuixTopAppBar(
            title = title,
            modifier = modifier,
            color = color,
            largeTitle = largeTitle ?: title,
            navigationIcon = navigationIcon,
            actions = actions,
            scrollBehavior = miuixBehavior,
            expandable = expandable,
        )
    }
}

@Composable
fun AppIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppIconButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            content = content,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        CouiIconButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            content = content,
        )
    } else {
        MiuixIconButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            content = content,
        )
    }
}

/** 主题自适应顶栏文字按钮：COUI 模式下使用原生 [CouiToolbarTextButton]，与顶栏 [CouiIconButton] 材质背景完全一致。 */
@Composable
fun AppToolbarTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppToolbarTextButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        CouiToolbarTextButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            colors = CouiIconButtonDefaults.toolbarTextButtonColors(
                contentColor = io.github.suqi8.coui.kmp.theme.COUITheme.colorScheme.labelPrimary,
            ),
        )
    } else {
        MiuixTextButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
        )
    }
}

/** 主题自适应弹出菜单项定义。 */
data class AppDropdownMenuItem(
    val text: String,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/** 主题自适应顶栏图标弹出菜单：COUI 模式下使用原生 [CouiOverlayIconDropdownMenu]。 */
@Composable
fun AppOverlayIconDropdownMenu(
    items: List<AppDropdownMenuItem>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppOverlayIconDropdownMenu(
            items = items,
            modifier = modifier,
            enabled = enabled,
            content = content,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        CouiOverlayIconDropdownMenu(
            entry = CouiDropdownEntry(
                items = items.map { item ->
                    CouiDropdownItem(
                        text = item.text,
                        enabled = item.enabled,
                        onClick = item.onClick,
                    )
                },
            ),
            modifier = modifier,
            enabled = enabled,
            content = content,
        )
    } else {
        MiuixOverlayIconDropdownMenu(
            entry = MiuixDropdownEntry(
                items = items.map { item ->
                    MiuixDropdownItem(
                        text = item.text,
                        enabled = item.enabled,
                        onClick = item.onClick,
                    )
                },
            ),
            modifier = modifier,
            enabled = enabled,
            content = content,
        )
    }
}

/**
 * 主题自适应基础组件：根据 [LocalThemeStyle] 在真实 COUI (ColorOS 17) 与 Miuix 组件间切换。
 */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    insideMargin: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppCard(
            modifier = modifier,
            insideMargin = insideMargin,
            content = content,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        CouiCard(
            modifier = modifier,
            insideMargin = insideMargin,
            content = content,
        )
    } else {
        MiuixCard(
            modifier = modifier,
            insideMargin = insideMargin,
            content = content,
        )
    }
}

@Composable
fun AppSmallTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppSmallTitle(text = text, modifier = modifier)
    } else if (LocalThemeStyle.current.isCoui) {
        CouiSmallTitle(text = text, modifier = modifier)
    } else {
        MiuixSmallTitle(text = text, modifier = modifier)
    }
}

@Composable
fun AppButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    minWidth: Dp? = null,
    insideMargin: PaddingValues? = null,
    content: @Composable RowScope.() -> Unit,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            primary = primary,
            minWidth = minWidth,
            insideMargin = insideMargin,
            content = content,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        CouiButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            minWidth = minWidth ?: CouiButtonDefaults.MinWidth,
            insideMargin = insideMargin ?: CouiButtonDefaults.InsideMargin,
            colors = if (primary) CouiButtonDefaults.buttonColorsPrimary() else CouiButtonDefaults.buttonColors(),
            content = content,
        )
    } else {
        MiuixButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            minWidth = minWidth ?: MiuixButtonDefaults.MinWidth,
            insideMargin = insideMargin ?: MiuixButtonDefaults.InsideMargin,
            colors = if (primary) MiuixButtonDefaults.buttonColorsPrimary() else MiuixButtonDefaults.buttonColors(),
            content = content,
        )
    }
}

@Composable
fun AppTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
    textStyle: TextStyle? = null,
    insideMargin: PaddingValues? = null,
    minHeight: Dp? = null,
    minWidth: Dp? = null,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppTextButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            primary = primary,
            textStyle = textStyle,
            insideMargin = insideMargin,
            minHeight = minHeight,
            minWidth = minWidth,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        CouiTextButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            minWidth = minWidth ?: CouiButtonDefaults.MinWidth,
            minHeight = minHeight ?: CouiButtonDefaults.MinHeight,
            insideMargin = insideMargin ?: CouiButtonDefaults.InsideMargin,
            textStyle = textStyle ?: io.github.suqi8.coui.kmp.theme.COUITheme.textStyles.buttonL,
            colors = if (primary) CouiButtonDefaults.textButtonColorsPrimary() else CouiButtonDefaults.textButtonColors(),
        )
    } else {
        MiuixTextButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            minWidth = minWidth ?: MiuixButtonDefaults.MinWidth,
            minHeight = minHeight ?: MiuixButtonDefaults.MinHeight,
            insideMargin = insideMargin ?: MiuixButtonDefaults.InsideMargin,
            textStyle = textStyle ?: top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles.button,
            colors = if (primary) MiuixButtonDefaults.textButtonColorsPrimary() else MiuixButtonDefaults.textButtonColors(),
        )
    }
}

@Composable
fun AppSwitchPreference(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppSwitchPreference(
            title = title,
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            summary = summary,
            enabled = enabled,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        CouiSwitchPreference(
            title = title,
            summary = summary,
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
        )
    } else {
        MiuixSwitchPreference(
            title = title,
            summary = summary,
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
        )
    }
}

/** 偏好项右侧辅助值文字：COUI 对齐原生 DropdownValueText（bodyS 13sp），Miuix 保持 body2（14sp）。 */
@Composable
fun AppPreferenceEndValueText(
    text: String,
    modifier: Modifier = Modifier,
) {
    val isMaterial = LocalThemeStyle.current.isMaterial
    val style = when {
        isMaterial -> MaterialTheme.typography.bodyMedium
        LocalThemeStyle.current.isCoui -> io.github.suqi8.coui.kmp.theme.COUITheme.textStyles.bodyS
        else -> top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles.body2
    }
    val textColor = if (isMaterial) {
        MaterialTheme.colorScheme.primary
    } else {
        top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.onSurfaceVariantActions
    }
    top.yukonga.miuix.kmp.basic.Text(
        text = text,
        style = style,
        color = textColor,
        modifier = modifier,
    )
}

@Composable
fun AppArrowPreference(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    endActions: @Composable RowScope.() -> Unit = {},
    onClick: (() -> Unit)? = null,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppArrowPreference(
            title = title,
            modifier = modifier,
            summary = summary,
            enabled = enabled,
            endActions = endActions,
            onClick = onClick,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        CouiArrowPreference(
            title = title,
            summary = summary,
            enabled = enabled,
            endActions = endActions,
            onClick = onClick,
            modifier = modifier,
        )
    } else {
        MiuixArrowPreference(
            title = title,
            summary = summary,
            enabled = enabled,
            endActions = endActions,
            onClick = onClick,
            modifier = modifier,
        )
    }
}

@Composable
fun AppCheckboxPreference(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppCheckboxPreference(
            title = title,
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            summary = summary,
            enabled = enabled,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        CouiCheckboxPreference(
            title = title,
            summary = summary,
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
        )
    } else {
        MiuixCheckboxPreference(
            title = title,
            summary = summary,
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
        )
    }
}

@Composable
fun AppOverlayDropdownPreference(
    items: List<String>,
    selectedIndex: Int,
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    showValue: Boolean = true,
    onSelectedIndexChange: ((Int) -> Unit)? = null,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppOverlayDropdownPreference(
            items = items,
            selectedIndex = selectedIndex,
            title = title,
            modifier = modifier,
            summary = summary,
            showValue = showValue,
            onSelectedIndexChange = onSelectedIndexChange,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        CouiOverlayDropdownPreference(
            items = items,
            selectedIndex = selectedIndex,
            title = title,
            summary = summary,
            showValue = showValue,
            onSelectedIndexChange = onSelectedIndexChange,
            modifier = modifier,
        )
    } else {
        MiuixOverlayDropdownPreference(
            items = items,
            selectedIndex = selectedIndex,
            title = title,
            summary = summary,
            showValue = showValue,
            onSelectedIndexChange = onSelectedIndexChange,
            modifier = modifier,
        )
    }
}

/**
 * 主题自适应分组列表卡片：
 * - COUI 模式下使用原生 [CouiCardListGroup]，自动注入 `CardListPosition` 与按压渐隐内缩分割线；
 * - Miuix 模式下使用 [MiuixCard]。
 */
class AppCardListScope {
    internal val items = mutableListOf<@Composable () -> Unit>()

    fun item(content: @Composable () -> Unit) {
        items.add(content)
    }
}

@Composable
fun AppCardListGroup(
    modifier: Modifier = Modifier,
    content: AppCardListScope.() -> Unit,
) {
    val scope = AppCardListScope().apply(content)
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppCardListGroup(
            modifier = modifier,
            items = scope.items,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        CouiCard(modifier = modifier) {
            CouiCardListGroup {
                scope.items.forEachIndexed { index, itemContent ->
                    item(key = index) {
                        itemContent()
                    }
                }
            }
        }
    } else {
        MiuixCard(modifier = modifier) {
            scope.items.forEach { itemContent ->
                itemContent()
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "",
    useLabelAsPlaceholder: Boolean = false,
    singleLine: Boolean = false,
    textStyle: TextStyle? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            label = label,
            useLabelAsPlaceholder = useLabelAsPlaceholder,
            singleLine = singleLine,
            textStyle = textStyle,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        if (textStyle != null) {
            CouiTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = modifier,
                label = label,
                useLabelAsPlaceholder = useLabelAsPlaceholder,
                singleLine = singleLine,
                textStyle = textStyle,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                leadingIcon = leadingIcon,
                trailingIcon = trailingIcon,
            )
        } else {
            CouiTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = modifier,
                label = label,
                useLabelAsPlaceholder = useLabelAsPlaceholder,
                singleLine = singleLine,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                leadingIcon = leadingIcon,
                trailingIcon = trailingIcon,
            )
        }
    } else {
        if (textStyle != null) {
            MiuixTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = modifier,
                label = label,
                useLabelAsPlaceholder = useLabelAsPlaceholder,
                singleLine = singleLine,
                textStyle = textStyle,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                leadingIcon = leadingIcon,
                trailingIcon = trailingIcon,
            )
        } else {
            MiuixTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = modifier,
                label = label,
                useLabelAsPlaceholder = useLabelAsPlaceholder,
                singleLine = singleLine,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                leadingIcon = leadingIcon,
                trailingIcon = trailingIcon,
            )
        }
    }
}

/** 卡片默认水平外边距：COUI 规范为 16.dp，Miuix 默认为 12.dp。 */
@Composable
fun appCardHorizontalPadding(): Dp = if (LocalThemeStyle.current.isCoui || LocalThemeStyle.current.isMaterial) 16.dp else 12.dp

/** 卡片默认圆角：跟随当前主题默认规格。 */
@Composable
fun appCardCornerRadius(): Dp = when {
    LocalThemeStyle.current.isMaterial -> MaterialCardCornerRadius
    LocalThemeStyle.current.isCoui -> CouiCardDefaults.CornerRadius
    else -> MiuixCardDefaults.CornerRadius
}

/** 主题自适应「更多」图标：Material 使用 MaterialRoundedIcons.MoreVert，COUI 使用 COUIIcons.Basic.More，Miuix 使用 MiuixIcons.Symbol.More。 */
@Composable
fun AppMoreIcon(
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    when {
        LocalThemeStyle.current.isMaterial -> MaterialIcon(imageVector = MaterialRoundedIcons.MoreVert, contentDescription = contentDescription, tint = tint, modifier = modifier)
        LocalThemeStyle.current.isCoui -> CouiIcon(imageVector = COUIIcons.Basic.CouiMoreIcon, contentDescription = contentDescription, tint = tint, modifier = modifier)
        else -> MiuixIcon(painter = rememberSymbolPainter(MiuixIcons.Symbol.MiuixMoreSymbol), contentDescription = contentDescription, tint = tint, modifier = modifier)
    }
}

/** 主题自适应「搜索」图标。 */
@Composable
fun AppSearchIcon(
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    when {
        LocalThemeStyle.current.isMaterial -> MaterialIcon(imageVector = MaterialRoundedIcons.Search, contentDescription = contentDescription, tint = tint, modifier = modifier)
        LocalThemeStyle.current.isCoui -> CouiIcon(imageVector = COUIIcons.Basic.CouiSearchIcon, contentDescription = contentDescription, tint = tint, modifier = modifier)
        else -> MiuixIcon(painter = rememberSymbolPainter(MiuixIcons.Symbol.MiuixSearchSymbol), contentDescription = contentDescription, tint = tint, modifier = modifier)
    }
}

/** 主题自适应「确认/勾选」图标。 */
@Composable
fun AppCheckIcon(
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    when {
        LocalThemeStyle.current.isMaterial -> MaterialIcon(imageVector = MaterialRoundedIcons.Check, contentDescription = contentDescription, tint = tint, modifier = modifier)
        LocalThemeStyle.current.isCoui -> CouiIcon(imageVector = COUIIcons.Basic.CouiCheckIcon, contentDescription = contentDescription, tint = tint, modifier = modifier)
        else -> MiuixIcon(painter = rememberSymbolPainter(MiuixIcons.Symbol.MiuixOkSymbol), contentDescription = contentDescription, tint = tint, modifier = modifier)
    }
}

@Composable
fun AppUndoIcon(
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialIcon(imageVector = MaterialRoundedIcons.Undo, contentDescription = contentDescription, tint = tint, modifier = modifier)
    } else {
        MiuixIcon(painter = rememberSymbolPainter(MiuixIcons.Symbol.MiuixUndoSymbol), contentDescription = contentDescription, tint = tint, modifier = modifier)
    }
}

@Composable
fun AppRedoIcon(
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialIcon(imageVector = MaterialRoundedIcons.Redo, contentDescription = contentDescription, tint = tint, modifier = modifier)
    } else {
        MiuixIcon(painter = rememberSymbolPainter(MiuixIcons.Symbol.MiuixRedoSymbol), contentDescription = contentDescription, tint = tint, modifier = modifier)
    }
}

@Composable
fun AppClearIcon(
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialIcon(imageVector = MaterialRoundedIcons.CleaningServices, contentDescription = contentDescription, tint = tint, modifier = modifier)
    } else {
        MiuixIcon(painter = rememberSymbolPainter(MiuixIcons.Symbol.MiuixClearSymbol), contentDescription = contentDescription, tint = tint, modifier = modifier)
    }
}

@Composable
fun AppSaveIcon(
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialIcon(imageVector = MaterialRoundedIcons.Save, contentDescription = contentDescription, tint = tint, modifier = modifier)
    } else {
        MiuixIcon(painter = rememberSymbolPainter(MiuixIcons.Symbol.MiuixSaveSymbol), contentDescription = contentDescription, tint = tint, modifier = modifier)
    }
}

@Composable
fun AppHistoryIcon(
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialIcon(imageVector = MaterialRoundedIcons.History, contentDescription = contentDescription, tint = tint, modifier = modifier)
    } else {
        MiuixIcon(painter = rememberSymbolPainter(MiuixIcons.Symbol.MiuixWorldClockSymbol), contentDescription = contentDescription, tint = tint, modifier = modifier)
    }
}

@Composable
fun AppFilterIcon(
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialIcon(imageVector = MaterialRoundedIcons.FilterList, contentDescription = contentDescription, tint = tint, modifier = modifier)
    } else {
        MiuixIcon(painter = rememberSymbolPainter(MiuixIcons.Symbol.MiuixFilterSymbol), contentDescription = contentDescription, tint = tint, modifier = modifier)
    }
}

@Composable
fun AppLockIcon(
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialIcon(imageVector = MaterialRoundedIcons.Lock, contentDescription = contentDescription, tint = tint, modifier = modifier)
    } else {
        MiuixIcon(painter = rememberSymbolPainter(MiuixIcons.Symbol.MiuixLockSymbol), contentDescription = contentDescription, tint = tint, modifier = modifier)
    }
}

@Composable
fun AppEditIcon(
    contentDescription: String?,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialIcon(imageVector = MaterialRoundedIcons.Edit, contentDescription = contentDescription, tint = tint, modifier = modifier)
    } else {
        MiuixIcon(painter = rememberSymbolPainter(MiuixIcons.Symbol.MiuixEditSymbol), contentDescription = contentDescription, tint = tint, modifier = modifier)
    }
}

@Composable
fun AppNumberPicker(
    value: Int,
    onValueChange: (Int) -> Unit,
    range: IntRange,
    modifier: Modifier = Modifier,
    label: (Int) -> String = { it.toString() },
    visibleItemCount: Int = 5,
    wrapAround: Boolean = false,
    textStyle: TextStyle? = null,
) {
    if (LocalThemeStyle.current.isCoui) {
        if (textStyle != null) {
            CouiNumberPicker(
                value = value,
                onValueChange = onValueChange,
                range = range,
                label = label,
                visibleItemCount = visibleItemCount,
                wrapAround = wrapAround,
                textStyle = textStyle,
                modifier = modifier,
            )
        } else {
            CouiNumberPicker(
                value = value,
                onValueChange = onValueChange,
                range = range,
                label = label,
                visibleItemCount = visibleItemCount,
                wrapAround = wrapAround,
                modifier = modifier,
            )
        }
    } else {
        if (textStyle != null) {
            MiuixNumberPicker(
                value = value,
                onValueChange = onValueChange,
                range = range,
                label = label,
                visibleItemCount = visibleItemCount,
                wrapAround = wrapAround,
                textStyle = textStyle,
                modifier = modifier,
            )
        } else {
            MiuixNumberPicker(
                value = value,
                onValueChange = onValueChange,
                range = range,
                label = label,
                visibleItemCount = visibleItemCount,
                wrapAround = wrapAround,
                modifier = modifier,
            )
        }
    }
}

@Composable
fun AppRadioButtonPreference(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppRadioButtonPreference(
            title = title,
            selected = selected,
            onClick = onClick,
            modifier = modifier,
            summary = summary,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        CouiRadioButtonPreference(
            title = title,
            selected = selected,
            onClick = onClick,
            summary = summary,
            modifier = modifier,
        )
    } else {
        MiuixRadioButtonPreference(
            title = title,
            selected = selected,
            onClick = onClick,
            summary = summary,
            modifier = modifier,
        )
    }
}

@Composable
fun AppLinearProgressIndicator(
    progress: Float? = null,
    modifier: Modifier = Modifier,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppLinearProgressIndicator(
            progress = progress,
            modifier = modifier,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        CouiLinearProgressIndicator(
            progress = progress,
            modifier = modifier,
        )
    } else {
        MiuixLinearProgressIndicator(
            progress = progress,
            modifier = modifier,
        )
    }
}

@Composable
fun AppInfiniteProgressIndicator(
    modifier: Modifier = Modifier,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppInfiniteProgressIndicator(modifier = modifier)
    } else if (LocalThemeStyle.current.isCoui) {
        CouiInfiniteProgressIndicator(modifier = modifier)
    } else {
        MiuixInfiniteProgressIndicator(modifier = modifier)
    }
}

@Composable
fun AppHorizontalDivider(
    modifier: Modifier = Modifier,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppHorizontalDivider(modifier = modifier)
    } else if (LocalThemeStyle.current.isCoui) {
        CouiHorizontalDivider(modifier = modifier)
    } else {
        MiuixHorizontalDivider(modifier = modifier)
    }
}

@Composable
fun AppSurface(
    modifier: Modifier = Modifier,
    shape: Shape = androidx.compose.ui.graphics.RectangleShape,
    color: Color = Color.Unspecified,
    content: @Composable () -> Unit,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppSurface(
            modifier = modifier,
            shape = shape,
            color = color,
            content = content,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        if (color != Color.Unspecified) {
            CouiSurface(modifier = modifier, shape = shape, color = color, content = content)
        } else {
            CouiSurface(modifier = modifier, shape = shape, content = content)
        }
    } else {
        if (color != Color.Unspecified) {
            MiuixSurface(modifier = modifier, shape = shape, color = color, content = content)
        } else {
            MiuixSurface(modifier = modifier, shape = shape, content = content)
        }
    }
}

@Composable
fun AppBasicComponent(
    title: String,
    modifier: Modifier = Modifier,
    titleColor: Color? = null,
    summary: String? = null,
    summaryColor: Color? = null,
    enabled: Boolean = true,
    endActions: @Composable RowScope.() -> Unit = {},
    onClick: (() -> Unit)? = null,
) {
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppBasicComponent(
            title = title,
            modifier = modifier,
            titleColor = titleColor,
            summary = summary,
            summaryColor = summaryColor,
            enabled = enabled,
            endActions = endActions,
            onClick = onClick,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        CouiBasicComponent(
            title = title,
            titleColor = if (titleColor != null) CouiBasicComponentDefaults.titleColor(color = titleColor) else CouiBasicComponentDefaults.titleColor(),
            summary = summary,
            summaryColor = if (summaryColor != null) CouiBasicComponentDefaults.summaryColor(color = summaryColor) else CouiBasicComponentDefaults.summaryColor(),
            enabled = enabled,
            endActions = endActions,
            onClick = onClick,
            modifier = modifier,
        )
    } else {
        MiuixBasicComponent(
            title = title,
            titleColor = if (titleColor != null) MiuixBasicComponentDefaults.titleColor(color = titleColor) else MiuixBasicComponentDefaults.titleColor(),
            summary = summary,
            summaryColor = if (summaryColor != null) MiuixBasicComponentDefaults.summaryColor(color = summaryColor) else MiuixBasicComponentDefaults.summaryColor(),
            enabled = enabled,
            endActions = endActions,
            onClick = onClick,
            modifier = modifier,
        )
    }
}

/** 主题自适应对话框操作按钮定义。 */
data class AppDialogAction(
    val text: String,
    val enabled: Boolean = true,
    val primary: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * 主题自适应对话框：
 * - COUI 模式下优先使用原生 [CouiDialogButtonBar]（自动对齐 ColorOS 17 按钮高度、间距与左右边距），
 *   正文放入 `customContent` 并保持 24.dp 水平边距；
 * - Miuix 模式下使用 [MiuixWindowDialog] 并保持原有按钮行排版。
 */
@Composable
fun AppWindowDialog(
    show: Boolean,
    title: String? = null,
    summary: String? = null,
    onDismissRequest: (() -> Unit)? = null,
    negativeAction: AppDialogAction? = null,
    neutralAction: AppDialogAction? = null,
    positiveAction: AppDialogAction? = null,
    content: @Composable () -> Unit = {},
) {
    val hasActions = negativeAction != null || neutralAction != null || positiveAction != null
    if (LocalThemeStyle.current.isMaterial) {
        MaterialAppWindowDialog(
            show = show,
            title = title,
            summary = summary,
            onDismissRequest = onDismissRequest,
            negativeAction = negativeAction,
            neutralAction = neutralAction,
            positiveAction = positiveAction,
            content = content,
        )
    } else if (LocalThemeStyle.current.isCoui) {
        // COUI 17 对话框材质（边缘高光 + 内阴影）。窗口级毛玻璃需要 OverlayDialog + CouiScaffold 宿主，
        // 这里用 WindowDialog 只能拿到材质描边；不支持 RuntimeShader 的设备自动回退为纯色面板。
        val materialEffectsEnabled = LocalEnableTopBarBlur.current && isCouiMaterialSupported()
        if (hasActions) {
            CouiWindowDialog(
                show = show,
                title = title,
                summary = summary,
                onDismissRequest = onDismissRequest,
                materialStroke = materialEffectsEnabled,
                customContent = {
                    Box(modifier = Modifier.padding(horizontal = 24.dp)) {
                        content()
                    }
                },
                content = {
                    CouiDialogButtonBar(
                        negative = negativeAction?.let {
                            CouiDialogButtonBarAction(
                                text = it.text,
                                enabled = it.enabled,
                                recommended = it.primary,
                                onClick = it.onClick,
                            )
                        },
                        neutral = neutralAction?.let {
                            CouiDialogButtonBarAction(
                                text = it.text,
                                enabled = it.enabled,
                                recommended = it.primary,
                                onClick = it.onClick,
                            )
                        },
                        positive = positiveAction?.let {
                            CouiDialogButtonBarAction(
                                text = it.text,
                                enabled = it.enabled,
                                recommended = it.primary,
                                onClick = it.onClick,
                            )
                        },
                    )
                },
            )
        } else {
            CouiWindowDialog(
                show = show,
                title = title,
                summary = summary,
                onDismissRequest = onDismissRequest,
                materialStroke = materialEffectsEnabled,
                customContent = {
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 24.dp)
                            .padding(bottom = 16.dp),
                    ) {
                        content()
                    }
                },
                content = {},
            )
        }
    } else {
        MiuixWindowDialog(
            show = show,
            title = title,
            summary = summary,
            onDismissRequest = onDismissRequest,
        ) {
            if (hasActions) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(modifier = Modifier.weight(1f, fill = false)) {
                        content()
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        negativeAction?.let { action ->
                            AppTextButton(
                                text = action.text,
                                enabled = action.enabled,
                                primary = action.primary,
                                onClick = action.onClick,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        neutralAction?.let { action ->
                            AppTextButton(
                                text = action.text,
                                enabled = action.enabled,
                                primary = action.primary,
                                onClick = action.onClick,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        positiveAction?.let { action ->
                            AppTextButton(
                                text = action.text,
                                enabled = action.enabled,
                                primary = action.primary,
                                onClick = action.onClick,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            } else {
                content()
            }
        }
    }
}
