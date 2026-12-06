package com.fmyron.exifbox.ui.theme

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.LocalContentColor as MaterialLocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.theme.LocalContentColor as MiuixLocalContentColor

private val SegmentedOuterRadius = 16.dp
private val SegmentedInnerRadius = 4.dp
internal val MaterialCardCornerRadius = 16.dp

private fun segmentedItemShape(index: Int, count: Int): RoundedCornerShape = when {
    count <= 1 -> RoundedCornerShape(SegmentedOuterRadius)
    index == 0 -> RoundedCornerShape(
        topStart = SegmentedOuterRadius,
        topEnd = SegmentedOuterRadius,
        bottomStart = SegmentedInnerRadius,
        bottomEnd = SegmentedInnerRadius,
    )
    index == count - 1 -> RoundedCornerShape(
        topStart = SegmentedInnerRadius,
        topEnd = SegmentedInnerRadius,
        bottomStart = SegmentedOuterRadius,
        bottomEnd = SegmentedOuterRadius,
    )
    else -> RoundedCornerShape(SegmentedInnerRadius)
}

@Composable
internal fun MaterialAppScaffold(
    modifier: Modifier,
    topBar: @Composable () -> Unit,
    bottomBar: @Composable () -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        modifier = modifier,
        topBar = topBar,
        bottomBar = bottomBar,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        content = content,
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MaterialAppTopAppBar(
    title: String,
    modifier: Modifier,
    color: Color,
    largeTitle: String?,
    navigationIcon: @Composable () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    scrollBehavior: TopAppBarScrollBehavior?,
    expandable: Boolean,
    hasBlur: Boolean,
) {
    // 毛玻璃生效时顶栏必须透明（模糊层在下面画）；否则优先用调用方给的颜色，
    // 保持 AppTopAppBar(color = ...) 在三个引擎下语义一致。
    val containerColor = when {
        hasBlur -> Color.Transparent
        color != Color.Unspecified -> color
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val scrolledColor = when {
        hasBlur -> Color.Transparent
        color != Color.Unspecified -> color
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val colors = TopAppBarDefaults.topAppBarColors(
        containerColor = containerColor,
        scrolledContainerColor = scrolledColor,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
        actionIconContentColor = MaterialTheme.colorScheme.onSurface,
    )
    val styledActions: @Composable RowScope.() -> Unit = {
        Row(
            modifier = Modifier.padding(end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            content = actions,
        )
    }
    if (expandable) {
        LargeFlexibleTopAppBar(
            title = {
                Text(
                    text = largeTitle ?: title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            modifier = modifier,
            navigationIcon = navigationIcon,
            actions = styledActions,
            colors = colors,
            scrollBehavior = scrollBehavior,
        )
    } else {
        TopAppBar(
            title = {
                if (title.isNotEmpty()) {
                    Text(
                        text = title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            modifier = modifier,
            navigationIcon = navigationIcon,
            actions = styledActions,
            colors = colors,
            scrollBehavior = scrollBehavior,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MaterialAppBackIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    FilledTonalIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        modifier = modifier.padding(start = 6.dp, end = 4.dp),
        enabled = enabled,
        colors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f),
            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
        ),
        content = content,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MaterialAppIconButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    IconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        modifier = modifier,
        enabled = enabled,
        content = content,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MaterialAppToolbarTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
) {
    TextButton(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(),
        modifier = modifier,
        enabled = enabled,
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun OffsetAnchoredExpressiveMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    anchorOffset: IntOffset = IntOffset.Zero,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        modifier = Modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(Constraints())
            val width = if (constraints.hasBoundedWidth) constraints.maxWidth else 0
            layout(width, 0) {
                placeable.place(anchorOffset.x, anchorOffset.y)
            }
        },
    ) {
        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = onDismissRequest,
        ) {
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShape(index = 0, count = 1),
                modifier = Modifier.verticalScroll(rememberScrollState()),
                content = content,
            )
        }
    }
}

private fun Modifier.trackPressPosition(onPress: (Offset) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        onPress(down.position)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MaterialAppOverlayIconDropdownMenu(
    items: List<AppDropdownMenuItem>,
    modifier: Modifier,
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        IconButton(
            onClick = { expanded = true },
            shapes = IconButtonDefaults.shapes(),
            enabled = enabled,
            content = content,
        )
        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShape(index = 0, count = 1),
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                items.forEach { item ->
                    DropdownMenuItem(
                        text = { Text(text = item.text) },
                        enabled = item.enabled,
                        onClick = {
                            expanded = false
                            item.onClick()
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun MaterialAppCard(
    modifier: Modifier,
    insideMargin: PaddingValues,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(MaterialCardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceBright,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier.padding(insideMargin),
            content = content,
        )
    }
}

@Composable
internal fun MaterialAppCardListGroup(
    modifier: Modifier,
    items: List<@Composable () -> Unit>,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        items.forEachIndexed { index, itemContent ->
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = segmentedItemShape(index, items.size),
                color = MaterialTheme.colorScheme.surfaceBright,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                itemContent()
            }
        }
    }
}

@Composable
internal fun MaterialAppSmallTitle(
    text: String,
    modifier: Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(horizontal = 20.dp, vertical = 10.dp),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MaterialAppButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    primary: Boolean,
    minWidth: Dp?,
    insideMargin: PaddingValues?,
    content: @Composable RowScope.() -> Unit,
) {
    val sizedModifier = if (minWidth != null) {
        modifier.defaultMinSize(minWidth = minWidth)
    } else {
        modifier
    }
    val padding = insideMargin ?: ButtonDefaults.ContentPadding
    val shapes = ButtonDefaults.shapes()
    val bridgedContent: @Composable RowScope.() -> Unit = {
        CompositionLocalProvider(MiuixLocalContentColor provides MaterialLocalContentColor.current) {
            content()
        }
    }
    if (primary) {
        Button(
            onClick = onClick,
            shapes = shapes,
            modifier = sizedModifier,
            enabled = enabled,
            contentPadding = padding,
            content = bridgedContent,
        )
    } else {
        FilledTonalButton(
            onClick = onClick,
            shapes = shapes,
            modifier = sizedModifier,
            enabled = enabled,
            contentPadding = padding,
            content = bridgedContent,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MaterialAppTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    primary: Boolean,
    textStyle: TextStyle?,
    insideMargin: PaddingValues?,
    minHeight: Dp?,
    minWidth: Dp?,
) {
    var sizedModifier = modifier
    if (minWidth != null || minHeight != null) {
        sizedModifier = sizedModifier.defaultMinSize(
            minWidth = minWidth ?: ButtonDefaults.MinWidth,
            minHeight = minHeight ?: ButtonDefaults.MinHeight,
        )
    }
    val padding = insideMargin ?: ButtonDefaults.ContentPadding
    val shapes = ButtonDefaults.shapes()
    val labelContent: @Composable RowScope.() -> Unit = {
        Text(
            text = text,
            style = textStyle ?: MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (primary) {
        Button(
            onClick = onClick,
            shapes = shapes,
            modifier = sizedModifier,
            enabled = enabled,
            contentPadding = padding,
            content = labelContent,
        )
    } else {
        FilledTonalButton(
            onClick = onClick,
            shapes = shapes,
            modifier = sizedModifier,
            enabled = enabled,
            contentPadding = padding,
            content = labelContent,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun materialTransparentListItemColors() = ListItemDefaults.colors(
    containerColor = Color.Transparent,
    contentColor = MaterialTheme.colorScheme.onSurface,
    supportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    trailingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    leadingContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MaterialAppSwitchPreference(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier,
    summary: String?,
    enabled: Boolean,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    ListItem(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onValueChange = { next ->
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onCheckedChange(next)
                },
            ),
        enabled = enabled,
        verticalAlignment = Alignment.CenterVertically,
        colors = materialTransparentListItemColors(),
        supportingContent = summary?.let {
            {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                interactionSource = interactionSource,
                thumbContent = {
                    Icon(
                        imageVector = if (checked) MaterialRoundedIcons.Check else MaterialRoundedIcons.Close,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                },
            )
        },
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
            )
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MaterialAppArrowPreference(
    title: String,
    modifier: Modifier,
    summary: String?,
    enabled: Boolean,
    endActions: @Composable RowScope.() -> Unit,
    onClick: (() -> Unit)?,
) {
    val rowModifier = if (onClick != null) {
        modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick)
    } else {
        modifier.fillMaxWidth()
    }
    ListItem(
        modifier = rowModifier,
        enabled = enabled,
        verticalAlignment = Alignment.CenterVertically,
        colors = materialTransparentListItemColors(),
        supportingContent = summary?.let {
            {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                endActions()
                Icon(
                    imageVector = MaterialRoundedIcons.ChevronRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
            )
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MaterialAppCheckboxPreference(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier,
    summary: String?,
    enabled: Boolean,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    ListItem(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onValueChange = { next ->
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onCheckedChange(next)
                },
            ),
        enabled = enabled,
        verticalAlignment = Alignment.CenterVertically,
        colors = materialTransparentListItemColors(),
        supportingContent = summary?.let {
            {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        trailingContent = {
            Checkbox(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                interactionSource = interactionSource,
            )
        },
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
            )
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MaterialAppRadioButtonPreference(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    summary: String?,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    ListItem(
        modifier = modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    onClick()
                },
            ),
        verticalAlignment = Alignment.CenterVertically,
        colors = materialTransparentListItemColors(),
        supportingContent = summary?.let {
            {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        trailingContent = {
            RadioButton(
                selected = selected,
                onClick = null,
                interactionSource = interactionSource,
            )
        },
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
            )
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MaterialAppOverlayDropdownPreference(
    items: List<String>,
    selectedIndex: Int,
    title: String,
    modifier: Modifier,
    summary: String?,
    showValue: Boolean,
    onSelectedIndexChange: ((Int) -> Unit)?,
) {
    var expanded by remember { mutableStateOf(false) }
    var pressOffset by remember { mutableStateOf(IntOffset.Zero) }
    val haptic = LocalHapticFeedback.current
    val selectedText = items.getOrNull(selectedIndex).orEmpty()
    Box(modifier = modifier.fillMaxWidth()) {
        ListItem(
            modifier = Modifier
                .fillMaxWidth()
                .trackPressPosition { pressOffset = it.round() }
                .clickable(enabled = items.isNotEmpty() && onSelectedIndexChange != null) {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    expanded = true
                },
            verticalAlignment = Alignment.CenterVertically,
            colors = materialTransparentListItemColors(),
            supportingContent = summary?.let {
                {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            trailingContent = if (showValue && selectedText.isNotEmpty()) {
                {
                    Text(
                        text = selectedText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                null
            },
            content = {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
        )
        OffsetAnchoredExpressiveMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            anchorOffset = pressOffset,
        ) {
            items.forEachIndexed { index, label ->
                val isSelected = index == selectedIndex
                SelectableDropdownMenuItem(
                    selected = isSelected,
                    onClick = {
                        expanded = false
                        haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                        onSelectedIndexChange?.invoke(index)
                    },
                    text = { Text(text = label) },
                    shapes = MenuDefaults.itemShape(index, items.size),
                    trailingContent = if (isSelected) {
                        {
                            Icon(
                                imageVector = MaterialRoundedIcons.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

@Composable
internal fun MaterialAppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier,
    label: String,
    useLabelAsPlaceholder: Boolean,
    singleLine: Boolean,
    textStyle: TextStyle?,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    leadingIcon: (@Composable () -> Unit)?,
    trailingIcon: (@Composable () -> Unit)?,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        textStyle = textStyle ?: MaterialTheme.typography.bodyLarge,
        label = if (!useLabelAsPlaceholder && label.isNotEmpty()) {
            { Text(text = label) }
        } else {
            null
        },
        placeholder = if (useLabelAsPlaceholder && label.isNotEmpty()) {
            { Text(text = label) }
        } else {
            null
        },
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        singleLine = singleLine,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        shape = RoundedCornerShape(16.dp),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MaterialAppLinearProgressIndicator(
    progress: Float?,
    modifier: Modifier,
) {
    if (progress != null) {
        LinearWavyProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = modifier,
        )
    } else {
        LinearWavyProgressIndicator(modifier = modifier)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MaterialAppInfiniteProgressIndicator(
    modifier: Modifier,
) {
    LoadingIndicator(modifier = modifier)
}

@Composable
internal fun MaterialAppHorizontalDivider(
    modifier: Modifier,
) {
    HorizontalDivider(
        modifier = modifier,
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
internal fun MaterialAppSurface(
    modifier: Modifier,
    shape: Shape,
    color: Color,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = if (color != Color.Unspecified) color else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        content = content,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MaterialAppBasicComponent(
    title: String,
    modifier: Modifier,
    titleColor: Color?,
    summary: String?,
    summaryColor: Color?,
    enabled: Boolean,
    endActions: @Composable RowScope.() -> Unit,
    onClick: (() -> Unit)?,
) {
    val rowModifier = if (onClick != null) {
        modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick)
    } else {
        modifier.fillMaxWidth()
    }
    ListItem(
        modifier = rowModifier,
        enabled = enabled,
        verticalAlignment = Alignment.CenterVertically,
        colors = materialTransparentListItemColors(),
        supportingContent = summary?.let {
            {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = summaryColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        trailingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                content = endActions,
            )
        },
        content = {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = titleColor ?: MaterialTheme.colorScheme.onSurface,
            )
        },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MaterialAppWindowDialog(
    show: Boolean,
    title: String?,
    summary: String?,
    onDismissRequest: (() -> Unit)?,
    negativeAction: AppDialogAction?,
    neutralAction: AppDialogAction?,
    positiveAction: AppDialogAction?,
    content: @Composable () -> Unit,
) {
    if (!show) return
    AlertDialog(
        onDismissRequest = { onDismissRequest?.invoke() },
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = title?.let {
            {
                Text(
                    text = it,
                    style = MaterialTheme.typography.headlineSmall,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!summary.isNullOrBlank()) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                content()
            }
        },
        confirmButton = {
            // 纯加载/进度类弹窗没有操作按钮：直接不渲染，避免留一个空 Row。
            if (neutralAction != null || positiveAction != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    neutralAction?.let { action ->
                        TextButton(
                            onClick = action.onClick,
                            shapes = ButtonDefaults.shapes(),
                            enabled = action.enabled,
                        ) {
                            Text(text = action.text)
                        }
                    }
                    positiveAction?.let { action ->
                        // M3E 的 shapes 参数没有默认值，不显式传会静默落到经典重载（不参与按压形变），
                        // 这里的按钮要与 MaterialAppButton / MaterialAppTextButton 保持一致。
                        if (action.primary) {
                            Button(
                                onClick = action.onClick,
                                shapes = ButtonDefaults.shapes(),
                                enabled = action.enabled,
                            ) {
                                Text(text = action.text)
                            }
                        } else {
                            TextButton(
                                onClick = action.onClick,
                                shapes = ButtonDefaults.shapes(),
                                enabled = action.enabled,
                            ) {
                                Text(text = action.text)
                            }
                        }
                    }
                }
            }
        },
        dismissButton = negativeAction?.let { action ->
            {
                TextButton(
                    onClick = action.onClick,
                    shapes = ButtonDefaults.shapes(),
                    enabled = action.enabled,
                ) {
                    Text(text = action.text)
                }
            }
        },
    )
}
