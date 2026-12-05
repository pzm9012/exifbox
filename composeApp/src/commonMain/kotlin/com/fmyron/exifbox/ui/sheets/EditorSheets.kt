package com.fmyron.exifbox.ui.sheets

import com.fmyron.exifbox.i18n.strings
import com.fmyron.exifbox.i18n.appStrings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.fmyron.exifbox.domain.PrivacyCleanOption
import com.fmyron.exifbox.domain.SaveMode
import com.fmyron.exifbox.domain.usecase.BatchTimeMode
import com.fmyron.exifbox.domain.usecase.BatchTimePlan
import com.fmyron.exifbox.domain.usecase.BatchTimePlanner
import com.fmyron.exifbox.domain.usecase.ExifDateTimeParts
import com.fmyron.exifbox.domain.usecase.ExifDateTimeUtils
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.NumberPicker
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.CheckboxPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

/** 手动输入时间不合法时的统一提示（格式错误、日期不存在、超出 1900–2100 共用一条）。 */
private fun manualTimeError(): String = appStrings().manualTimeError

/** EXIF 时间转键盘输入框文本（`YYYY-MM-DD HH:mm:ss`），与 `ExifDateTimeUtils.parseFlexible` 对齐。 */
private fun ExifDateTimeParts.toManualInputText(): String =
    ExifDateTimeUtils.format(this).replaceFirst(':', '-').replaceFirst(':', '-')

@Composable
fun TimeEditBottomSheet(
    show: Boolean,
    initialDateTime: String,
    isBatchMode: Boolean,
    initialPlan: BatchTimePlan?,
    onDismiss: () -> Unit,
    onApplySingleTime: (dateTime: String) -> Unit,
    onApplyBatchPlan: (BatchTimePlan) -> Unit,
) {
    val parsedInitial = remember(show, initialDateTime) {
        ExifDateTimeUtils.parse(initialDateTime) ?: ExifDateTimeParts(2026, 1, 1, 12, 0, 0)
    }
    var mode by remember(show, isBatchMode, initialPlan) {
        mutableStateOf(BatchTimePlanner.initialModeFor(initialPlan, isBatchMode))
    }
    // 与 ExifDateTimeUtils.parse 的合法域（1900..2100）保持一致，避免老照片年份被静默钳制
    var year by remember(show, parsedInitial) { mutableIntStateOf(parsedInitial.year.coerceIn(1900, 2100)) }
    var month by remember(show, parsedInitial) { mutableIntStateOf(parsedInitial.month.coerceIn(1, 12)) }
    var day by remember(show, parsedInitial) {
        mutableIntStateOf(parsedInitial.day.coerceIn(1, ExifDateTimeUtils.daysInMonth(year, month)))
    }
    var hour by remember(show, parsedInitial) { mutableIntStateOf(parsedInitial.hour.coerceIn(0, 23)) }
    var minute by remember(show, parsedInitial) { mutableIntStateOf(parsedInitial.minute.coerceIn(0, 59)) }
    var second by remember(show, parsedInitial) { mutableIntStateOf(parsedInitial.second.coerceIn(0, 59)) }

    val initialOffsetSeconds = initialPlan?.takeIf { it.mode == BatchTimeMode.OFFSET }?.offsetSeconds ?: 0L
    val initialAbs = if (initialOffsetSeconds < 0) -initialOffsetSeconds else initialOffsetSeconds
    var offsetIsAdvance by remember(show, initialPlan) {
        mutableStateOf(initialOffsetSeconds >= 0)
    }
    var offsetDays by remember(show, initialPlan) {
        mutableIntStateOf((initialAbs / 86400).toInt())
    }
    var offsetHours by remember(show, initialPlan) {
        mutableIntStateOf(((initialAbs % 86400) / 3600).toInt())
    }
    var offsetMinutesValue by remember(show, initialPlan) {
        mutableIntStateOf(((initialAbs % 3600) / 60).toInt())
    }
    var offsetSecondsValue by remember(show, initialPlan) {
        mutableIntStateOf((initialAbs % 60).toInt())
    }
    var stepSeconds by remember(show, initialPlan) {
        mutableIntStateOf((initialPlan?.stepSeconds ?: 1).coerceIn(1, 60))
    }
    val absOffsetSeconds = ((offsetDays * 24L + offsetHours) * 60L + offsetMinutesValue) * 60L +
        offsetSecondsValue
    val totalOffsetSeconds = if (offsetIsAdvance) absOffsetSeconds else -absOffsetSeconds

    val maxDays = ExifDateTimeUtils.daysInMonth(year, month)
    val clampedDay = day.coerceIn(1, maxDays)
    val formattedPreview = ExifDateTimeUtils.format(
        ExifDateTimeParts(year, month, clampedDay, hour, minute, second),
    )
    var isManualTimeInput by remember(show, mode) { mutableStateOf(false) }
    var manualTimeText by remember(show, mode) {
        mutableStateOf(ExifDateTimeParts(year, month, clampedDay, hour, minute, second).toManualInputText())
    }
    var manualTimeError by remember(show, mode) { mutableStateOf<String?>(null) }
    val manualFocusRequester = remember { FocusRequester() }

    LaunchedEffect(isManualTimeInput) {
        if (isManualTimeInput) {
            try {
                manualFocusRequester.requestFocus()
            } catch (_: Throwable) {
            }
        }
    }

    fun syncManualTextFromWheels(
        y: Int = year,
        m: Int = month,
        d: Int = day,
        h: Int = hour,
        min: Int = minute,
        s: Int = second,
    ) {
        val safeDay = d.coerceIn(1, ExifDateTimeUtils.daysInMonth(y, m))
        manualTimeText = ExifDateTimeParts(y, m, safeDay, h, min, s).toManualInputText()
        manualTimeError = null
    }

    WindowDialog(
        show = show,
        title = if (isBatchMode) strings().batchTimeSheetTitle else strings().singleTimeSheetTitle,
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                RadioButtonPreference(
                    title = strings().batchModeUniformTitle,
                    summary = strings().batchModeUniformSummary,
                    selected = mode == BatchTimeMode.UNIFORM,
                    onClick = { mode = BatchTimeMode.UNIFORM },
                )
                RadioButtonPreference(
                    title = strings().batchModeOffsetTitle,
                    summary = strings().batchModeOffsetSummary,
                    selected = mode == BatchTimeMode.OFFSET,
                    onClick = { mode = BatchTimeMode.OFFSET },
                )
                if (isBatchMode) {
                    RadioButtonPreference(
                        title = strings().batchModeSequentialTitle,
                        summary = strings().batchModeSequentialSummary,
                        selected = mode == BatchTimeMode.SEQUENTIAL,
                        onClick = { mode = BatchTimeMode.SEQUENTIAL },
                    )
                }
                RadioButtonPreference(
                    title = strings().batchModeFilenameTitle,
                    summary = strings().batchModeFilenameSummary,
                    selected = mode == BatchTimeMode.FROM_FILENAME,
                    onClick = { mode = BatchTimeMode.FROM_FILENAME },
                )
            }

            if (mode == BatchTimeMode.UNIFORM || mode == BatchTimeMode.SEQUENTIAL) {
                if (isManualTimeInput) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        TextField(
                            value = manualTimeText,
                            onValueChange = { next ->
                                manualTimeText = next
                                manualTimeError = null
                                ExifDateTimeUtils.parseFlexible(next)?.let { parsed ->
                                    year = parsed.year
                                    month = parsed.month
                                    day = parsed.day
                                    hour = parsed.hour
                                    minute = parsed.minute
                                    second = parsed.second
                                }
                            },
                            label = "YYYY-MM-DD HH:mm:ss",
                            singleLine = true,
                            textStyle = MiuixTheme.textStyles.main.copy(fontFeatureSettings = "tnum"),
                            trailingIcon = {
                                Text(
                                    text = strings().done,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable {
                                            val parsed = ExifDateTimeUtils.parseFlexible(manualTimeText)
                                            if (parsed != null) {
                                                year = parsed.year
                                                month = parsed.month
                                                day = parsed.day
                                                hour = parsed.hour
                                                minute = parsed.minute
                                                second = parsed.second
                                                manualTimeError = null
                                                isManualTimeInput = false
                                            } else {
                                                manualTimeError = manualTimeError()
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    val parsed = ExifDateTimeUtils.parseFlexible(manualTimeText)
                                    if (parsed != null) {
                                        year = parsed.year
                                        month = parsed.month
                                        day = parsed.day
                                        hour = parsed.hour
                                        minute = parsed.minute
                                        second = parsed.second
                                        manualTimeError = null
                                        isManualTimeInput = false
                                    } else {
                                        manualTimeError = manualTimeError()
                                    }
                                },
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(manualFocusRequester),
                        )
                        manualTimeError?.let { err ->
                            Text(
                                text = err,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.error,
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                manualTimeText =
                                    ExifDateTimeParts(year, month, clampedDay, hour, minute, second)
                                        .toManualInputText()
                                manualTimeError = null
                                isManualTimeInput = true
                            }
                            .padding(vertical = 8.dp, horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = formattedPreview,
                            style = MiuixTheme.textStyles.headline2.copy(
                                fontFeatureSettings = "tnum",
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MiuixTheme.colorScheme.primary,
                        )
                    }
                }

                // 日期滚轮
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NumberPicker(
                            value = year,
                            onValueChange = { newYear ->
                                year = newYear
                                val safeDay = day.coerceIn(1, ExifDateTimeUtils.daysInMonth(newYear, month))
                                day = safeDay
                                syncManualTextFromWheels(y = newYear, d = safeDay)
                            },
                            range = 1900..2100,
                            label = { appStrings().yearLabel(it) },
                            visibleItemCount = 3,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1.2f),
                        )
                        NumberPicker(
                            value = month,
                            onValueChange = { newMonth ->
                                month = newMonth
                                val safeDay = day.coerceIn(1, ExifDateTimeUtils.daysInMonth(year, newMonth))
                                day = safeDay
                                syncManualTextFromWheels(m = newMonth, d = safeDay)
                            },
                            range = 1..12,
                            label = { appStrings().monthLabel(it) },
                            visibleItemCount = 3,
                            wrapAround = true,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1f),
                        )
                        NumberPicker(
                            value = clampedDay,
                            onValueChange = { newDay ->
                                day = newDay
                                syncManualTextFromWheels(d = newDay)
                            },
                            range = 1..maxDays,
                            label = { appStrings().dayLabel(it) },
                            visibleItemCount = 3,
                            wrapAround = true,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // 时间滚轮
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NumberPicker(
                            value = hour,
                            onValueChange = { newHour ->
                                hour = newHour
                                syncManualTextFromWheels(h = newHour)
                            },
                            range = 0..23,
                            label = { it.toString().padStart(2, '0') },
                            visibleItemCount = 3,
                            wrapAround = true,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1f),
                        )
                        NumberPicker(
                            value = minute,
                            onValueChange = { newMinute ->
                                minute = newMinute
                                syncManualTextFromWheels(min = newMinute)
                            },
                            range = 0..59,
                            label = { it.toString().padStart(2, '0') },
                            visibleItemCount = 3,
                            wrapAround = true,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1f),
                        )
                        NumberPicker(
                            value = second,
                            onValueChange = { newSecond ->
                                second = newSecond
                                syncManualTextFromWheels(s = newSecond)
                            },
                            range = 0..59,
                            label = { it.toString().padStart(2, '0') },
                            visibleItemCount = 3,
                            wrapAround = true,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (mode == BatchTimeMode.OFFSET) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    RadioButtonPreference(
                        title = strings().offsetForwardTitle,
                        summary = strings().offsetForwardSummary,
                        selected = offsetIsAdvance,
                        onClick = { offsetIsAdvance = true },
                    )
                    RadioButtonPreference(
                        title = strings().offsetBackwardTitle,
                        summary = strings().offsetBackwardSummary,
                        selected = !offsetIsAdvance,
                        onClick = { offsetIsAdvance = false },
                    )
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NumberPicker(
                            value = offsetDays,
                            onValueChange = { offsetDays = it },
                            range = 0..30,
                            label = { appStrings().daysUnit(it) },
                            visibleItemCount = 3,
                            wrapAround = true,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1.1f),
                        )
                        NumberPicker(
                            value = offsetHours,
                            onValueChange = { offsetHours = it },
                            range = 0..23,
                            label = { appStrings().hoursUnit(it) },
                            visibleItemCount = 3,
                            wrapAround = true,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1f),
                        )
                        NumberPicker(
                            value = offsetMinutesValue,
                            onValueChange = { offsetMinutesValue = it },
                            range = 0..59,
                            label = { appStrings().minutesUnit(it) },
                            visibleItemCount = 3,
                            wrapAround = true,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1f),
                        )
                        NumberPicker(
                            value = offsetSecondsValue,
                            onValueChange = { offsetSecondsValue = it },
                            range = 0..59,
                            label = { appStrings().secondsUnit(it) },
                            visibleItemCount = 3,
                            wrapAround = true,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                Text(
                    text = if (absOffsetSeconds == 0L) {
                        strings().offsetZeroHint
                    } else {
                        strings().offsetPreviewHint(BatchTimePlanner.formatOffsetSeconds(totalOffsetSeconds))
                    },
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }

            if (mode == BatchTimeMode.SEQUENTIAL) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = strings().sequentialStepLabel,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        NumberPicker(
                            value = stepSeconds,
                            onValueChange = { stepSeconds = it },
                            range = 1..60,
                            label = { appStrings().secondsUnit(it) },
                            visibleItemCount = 3,
                            wrapAround = true,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (mode == BatchTimeMode.FROM_FILENAME) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = strings().filenameExtractTitle,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = strings().filenameExtractDescription,
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = strings().cancel,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = when {
                        mode == BatchTimeMode.UNIFORM -> strings().applyTimeButton
                        isBatchMode -> strings().applyBatchRuleButton
                        else -> strings().applyTimeRuleButton
                    },
                    enabled = !(mode == BatchTimeMode.OFFSET && absOffsetSeconds == 0L),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        if (mode == BatchTimeMode.OFFSET && absOffsetSeconds == 0L) {
                            return@TextButton
                        }
                        var effectiveDateTime = formattedPreview
                        if ((mode == BatchTimeMode.UNIFORM || mode == BatchTimeMode.SEQUENTIAL) && isManualTimeInput) {
                            val parsed = ExifDateTimeUtils.parseFlexible(manualTimeText)
                            if (parsed == null) {
                                manualTimeError = manualTimeError()
                                return@TextButton
                            }
                            year = parsed.year
                            month = parsed.month
                            day = parsed.day
                            hour = parsed.hour
                            minute = parsed.minute
                            second = parsed.second
                            effectiveDateTime = ExifDateTimeUtils.format(parsed)
                        }
                        when {
                            mode == BatchTimeMode.UNIFORM ->
                                onApplySingleTime(effectiveDateTime)

                            mode == BatchTimeMode.OFFSET -> onApplyBatchPlan(
                                BatchTimePlan(
                                    mode = BatchTimeMode.OFFSET,
                                    offsetSeconds = totalOffsetSeconds,
                                ),
                            )

                            mode == BatchTimeMode.SEQUENTIAL -> onApplyBatchPlan(
                                BatchTimePlan(
                                    mode = BatchTimeMode.SEQUENTIAL,
                                    baseDateTime = effectiveDateTime,
                                    stepSeconds = stepSeconds,
                                ),
                            )

                            else -> onApplyBatchPlan(
                                BatchTimePlan(mode = BatchTimeMode.FROM_FILENAME),
                            )
                        }
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
fun PrivacyCleanDialog(
    show: Boolean,
    selectedOptions: Set<PrivacyCleanOption>,
    onToggleOption: (PrivacyCleanOption, Boolean) -> Unit,
    onConfirmClean: (Set<PrivacyCleanOption>) -> Unit,
    onDismiss: () -> Unit,
) {
    val allSelected = PrivacyCleanOption.ALL_METADATA in selectedOptions
    WindowDialog(
        show = show,
        title = strings().privacyCleanTitle,
        summary = strings().privacySheetSummary,
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.fillMaxWidth()) {
                CheckboxPreference(
                    title = strings().privacyLocationTitle,
                    summary = strings().privacyLocationSummary,
                    checked = allSelected || PrivacyCleanOption.LOCATION in selectedOptions,
                    onCheckedChange = { onToggleOption(PrivacyCleanOption.LOCATION, it) },
                )
                CheckboxPreference(
                    title = strings().privacyTimeTitle,
                    summary = strings().privacyTimeSummary,
                    checked = allSelected || PrivacyCleanOption.TIME in selectedOptions,
                    onCheckedChange = { onToggleOption(PrivacyCleanOption.TIME, it) },
                )
                CheckboxPreference(
                    title = strings().privacyDeviceTitle,
                    summary = strings().privacyDeviceSummary,
                    checked = allSelected || PrivacyCleanOption.DEVICE in selectedOptions,
                    onCheckedChange = { onToggleOption(PrivacyCleanOption.DEVICE, it) },
                )
                CheckboxPreference(
                    title = strings().privacyAllTitle,
                    summary = strings().privacyAllSummary,
                    checked = allSelected,
                    onCheckedChange = { onToggleOption(PrivacyCleanOption.ALL_METADATA, it) },
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = strings().cancel,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = strings().privacyConfirmButton,
                    enabled = selectedOptions.isNotEmpty(),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        onConfirmClean(selectedOptions)
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
fun SaveModeBottomSheet(
    show: Boolean,
    canModifyOriginal: Boolean,
    disabledReason: String?,
    onConfirmSave: (mode: SaveMode, rememberChoice: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var rememberChoice by remember(show) { mutableStateOf(false) }

    WindowDialog(
        show = show,
        title = strings().saveModeSheetTitle,
        summary = if (!canModifyOriginal && !disabledReason.isNullOrBlank()) {
            strings().saveModeOriginalUnavailable(disabledReason)
        } else {
            null
        },
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CheckboxPreference(
                title = strings().saveModeRememberChoice,
                checked = rememberChoice,
                onCheckedChange = { rememberChoice = it },
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(
                    text = strings().saveModeModifyOriginal,
                    enabled = canModifyOriginal,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        onConfirmSave(SaveMode.MODIFY_ORIGINAL, rememberChoice)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = strings().saveModeSaveAsNew,
                    colors = if (canModifyOriginal) {
                        ButtonDefaults.textButtonColors()
                    } else {
                        ButtonDefaults.textButtonColorsPrimary()
                    },
                    onClick = {
                        onConfirmSave(SaveMode.SAVE_AS_NEW, rememberChoice)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    text = strings().cancel,
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
fun LocationEditDialog(
    show: Boolean,
    initialLatitude: Double?,
    initialLongitude: Double?,
    onConfirm: (latitude: Double, longitude: Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var latInput by remember(show, initialLatitude) {
        mutableStateOf(initialLatitude?.toString().orEmpty())
    }
    var lonInput by remember(show, initialLongitude) {
        mutableStateOf(initialLongitude?.toString().orEmpty())
    }
    var errorMessage by remember(show) { mutableStateOf<String?>(null) }

    WindowDialog(
        show = show,
        title = strings().locationDialogTitle,
        summary = strings().locationDialogSummary,
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(
                value = latInput,
                onValueChange = {
                    latInput = it
                    errorMessage = null
                },
                label = strings().locationLatLabel,
                singleLine = true,
                textStyle = MiuixTheme.textStyles.main.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.fillMaxWidth(),
            )
            TextField(
                value = lonInput,
                onValueChange = {
                    lonInput = it
                    errorMessage = null
                },
                label = strings().locationLonLabel,
                singleLine = true,
                textStyle = MiuixTheme.textStyles.main.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.fillMaxWidth(),
            )
            errorMessage?.let { err ->
                Text(
                    text = err,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.error,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = strings().cancel,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = strings().locationApplyButton,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        val lat = latInput.trim().toDoubleOrNull()
                        val lon = lonInput.trim().toDoubleOrNull()
                        when {
                            lat == null || lat !in -90.0..90.0 -> {
                                errorMessage = appStrings().locationLatInvalid
                            }
                            lon == null || lon !in -180.0..180.0 -> {
                                errorMessage = appStrings().locationLonInvalid
                            }
                            else -> {
                                onConfirm(lat, lon)
                                onDismiss()
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
fun TextMetadataEditDialog(
    show: Boolean,
    title: String,
    summary: String,
    label: String,
    initialValue: String,
    onConfirm: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember(show, initialValue) { mutableStateOf(initialValue) }

    WindowDialog(
        show = show,
        title = title,
        summary = summary,
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextField(
                value = input,
                onValueChange = { input = it },
                label = label,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = strings().cancel,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = strings().clear,
                    onClick = {
                        onClear()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = strings().apply,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        val trimmed = input.trim()
                        if (trimmed.isEmpty()) {
                            onClear()
                        } else {
                            onConfirm(trimmed)
                        }
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
