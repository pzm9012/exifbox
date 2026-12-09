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
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.fmyron.exifbox.ui.theme.AppCheckboxPreference
import com.fmyron.exifbox.ui.theme.AppTextButton
import com.fmyron.exifbox.ui.theme.AppTextField
import com.fmyron.exifbox.ui.theme.AppDialogAction
import com.fmyron.exifbox.ui.theme.AppNumberPicker
import com.fmyron.exifbox.ui.theme.AppRadioButtonPreference
import com.fmyron.exifbox.ui.theme.AppWindowDialog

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

    AppWindowDialog(
        show = show,
        title = if (isBatchMode) strings().batchTimeSheetTitle else strings().singleTimeSheetTitle,
        onDismissRequest = onDismiss,
        negativeAction = AppDialogAction(
            text = strings().cancel,
            onClick = onDismiss,
        ),
        positiveAction = AppDialogAction(
            text = when {
                mode == BatchTimeMode.UNIFORM -> strings().applyTimeButton
                isBatchMode -> strings().applyBatchRuleButton
                else -> strings().applyTimeRuleButton
            },
            enabled = !(mode == BatchTimeMode.OFFSET && absOffsetSeconds == 0L),
            primary = true,
            onClick = {
                if (mode == BatchTimeMode.OFFSET && absOffsetSeconds == 0L) {
                    return@AppDialogAction
                }
                var effectiveDateTime = formattedPreview
                if ((mode == BatchTimeMode.UNIFORM || mode == BatchTimeMode.SEQUENTIAL) && isManualTimeInput) {
                    val parsed = ExifDateTimeUtils.parseFlexible(manualTimeText)
                    if (parsed == null) {
                        manualTimeError = manualTimeError()
                        return@AppDialogAction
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
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                AppRadioButtonPreference(
                    title = strings().batchModeUniformTitle,
                    summary = strings().batchModeUniformSummary,
                    selected = mode == BatchTimeMode.UNIFORM,
                    onClick = { mode = BatchTimeMode.UNIFORM },
                )
                AppRadioButtonPreference(
                    title = strings().batchModeOffsetTitle,
                    summary = strings().batchModeOffsetSummary,
                    selected = mode == BatchTimeMode.OFFSET,
                    onClick = { mode = BatchTimeMode.OFFSET },
                )
                if (isBatchMode) {
                    AppRadioButtonPreference(
                        title = strings().batchModeSequentialTitle,
                        summary = strings().batchModeSequentialSummary,
                        selected = mode == BatchTimeMode.SEQUENTIAL,
                        onClick = { mode = BatchTimeMode.SEQUENTIAL },
                    )
                }
                AppRadioButtonPreference(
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
                        AppTextField(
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
                        AppNumberPicker(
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
                        AppNumberPicker(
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
                        AppNumberPicker(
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
                        AppNumberPicker(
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
                        AppNumberPicker(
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
                        AppNumberPicker(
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
                    AppRadioButtonPreference(
                        title = strings().offsetForwardTitle,
                        summary = strings().offsetForwardSummary,
                        selected = offsetIsAdvance,
                        onClick = { offsetIsAdvance = true },
                    )
                    AppRadioButtonPreference(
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
                        AppNumberPicker(
                            value = offsetDays,
                            onValueChange = { offsetDays = it },
                            range = 0..30,
                            label = { appStrings().daysUnit(it) },
                            visibleItemCount = 3,
                            wrapAround = true,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1.1f),
                        )
                        AppNumberPicker(
                            value = offsetHours,
                            onValueChange = { offsetHours = it },
                            range = 0..23,
                            label = { appStrings().hoursUnit(it) },
                            visibleItemCount = 3,
                            wrapAround = true,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1f),
                        )
                        AppNumberPicker(
                            value = offsetMinutesValue,
                            onValueChange = { offsetMinutesValue = it },
                            range = 0..59,
                            label = { appStrings().minutesUnit(it) },
                            visibleItemCount = 3,
                            wrapAround = true,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1f),
                        )
                        AppNumberPicker(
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
                        AppNumberPicker(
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
    AppWindowDialog(
        show = show,
        title = strings().privacyCleanTitle,
        summary = strings().privacySheetSummary,
        onDismissRequest = onDismiss,
        negativeAction = AppDialogAction(text = strings().cancel, onClick = onDismiss),
        positiveAction = AppDialogAction(
            text = strings().privacyConfirmButton,
            enabled = selectedOptions.isNotEmpty(),
            primary = true,
            onClick = {
                onConfirmClean(selectedOptions)
                onDismiss()
            },
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            AppCheckboxPreference(
                title = strings().privacyLocationTitle,
                summary = strings().privacyLocationSummary,
                checked = allSelected || PrivacyCleanOption.LOCATION in selectedOptions,
                onCheckedChange = { onToggleOption(PrivacyCleanOption.LOCATION, it) },
            )
            AppCheckboxPreference(
                title = strings().privacyTimeTitle,
                summary = strings().privacyTimeSummary,
                checked = allSelected || PrivacyCleanOption.TIME in selectedOptions,
                onCheckedChange = { onToggleOption(PrivacyCleanOption.TIME, it) },
            )
            AppCheckboxPreference(
                title = strings().privacyDeviceTitle,
                summary = strings().privacyDeviceSummary,
                checked = allSelected || PrivacyCleanOption.DEVICE in selectedOptions,
                onCheckedChange = { onToggleOption(PrivacyCleanOption.DEVICE, it) },
            )
            AppCheckboxPreference(
                title = strings().privacyAllTitle,
                summary = strings().privacyAllSummary,
                checked = allSelected,
                onCheckedChange = { onToggleOption(PrivacyCleanOption.ALL_METADATA, it) },
            )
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
    /** iOS 只读副本：提供「授权后重新选图」入口；其余平台传 null 不显示。 */
    onRequestAlbumAccess: (() -> Unit)? = null,
    /** iOS 实况照片「存为新图」会丢失配对视频：弹窗内提前提示。 */
    livePhotoSaveAsNewWarning: String? = null,
) {
    var rememberChoice by remember(show) { mutableStateOf(false) }

    AppWindowDialog(
        show = show,
        title = strings().saveModeSheetTitle,
        summary = if (!canModifyOriginal && !disabledReason.isNullOrBlank()) {
            strings().saveModeOriginalUnavailable(disabledReason)
        } else {
            null
        },
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!livePhotoSaveAsNewWarning.isNullOrBlank()) {
                Text(
                    text = livePhotoSaveAsNewWarning,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            AppCheckboxPreference(
                title = strings().saveModeRememberChoice,
                checked = rememberChoice,
                onCheckedChange = { rememberChoice = it },
            )

            // 只读副本（拿不到 PHAsset）时，「授权」并不能把当前副本变成可写，
            // 真正的出路是授权后重新从相册选一次，因此这里直接给出该入口。
            if (!canModifyOriginal && onRequestAlbumAccess != null) {
                AppTextButton(
                    text = strings().saveModeRequestAlbumAccess,
                    onClick = {
                        onRequestAlbumAccess()
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AppTextButton(
                    text = strings().saveModeModifyOriginal,
                    enabled = canModifyOriginal,
                    primary = true,
                    onClick = {
                        onConfirmSave(SaveMode.MODIFY_ORIGINAL, rememberChoice)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                AppTextButton(
                    text = strings().saveModeSaveAsNew,
                    primary = !canModifyOriginal,
                    onClick = {
                        onConfirmSave(SaveMode.SAVE_AS_NEW, rememberChoice)
                        onDismiss()
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                AppTextButton(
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

    AppWindowDialog(
        show = show,
        title = strings().locationDialogTitle,
        summary = strings().locationDialogSummary,
        onDismissRequest = onDismiss,
        negativeAction = AppDialogAction(text = strings().cancel, onClick = onDismiss),
        positiveAction = AppDialogAction(
            text = strings().locationApplyButton,
            primary = true,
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
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppTextField(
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
            AppTextField(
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

    AppWindowDialog(
        show = show,
        title = title,
        summary = summary,
        onDismissRequest = onDismiss,
        negativeAction = AppDialogAction(text = strings().cancel, onClick = onDismiss),
        neutralAction = AppDialogAction(
            text = strings().clear,
            onClick = {
                onClear()
                onDismiss()
            },
        ),
        positiveAction = AppDialogAction(
            text = strings().apply,
            primary = true,
            onClick = {
                val trimmed = input.trim()
                if (trimmed.isEmpty()) {
                    onClear()
                } else {
                    onConfirm(trimmed)
                }
                onDismiss()
            },
        ),
    ) {
        AppTextField(
            value = input,
            onValueChange = { input = it },
            label = label,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
