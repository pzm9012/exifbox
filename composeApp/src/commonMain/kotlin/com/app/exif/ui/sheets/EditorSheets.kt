package com.app.exif.ui.sheets

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.app.exif.domain.PrivacyCleanPreset
import com.app.exif.domain.SaveMode
import com.app.exif.domain.usecase.ExifDateTimeParts
import com.app.exif.domain.usecase.ExifDateTimeUtils
import com.app.exif.ui.workbench.TimeEditMode
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.NumberPicker
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowBottomSheet
import top.yukonga.miuix.kmp.window.WindowDialog

@Composable
fun TimeEditBottomSheet(
    show: Boolean,
    initialDateTime: String,
    initialOffset: String,
    isBatchMode: Boolean,
    onDismiss: () -> Unit,
    onApplySingleTime: (dateTime: String, offset: String) -> Unit,
    onApplyBatchFilenameExtract: () -> Unit,
) {
    val parsedInitial = remember(show, initialDateTime) {
        ExifDateTimeUtils.parse(initialDateTime) ?: ExifDateTimeParts(2026, 1, 1, 12, 0, 0)
    }
    var mode by remember(show) { mutableStateOf(TimeEditMode.SINGLE_SET) }
    var year by remember(show, parsedInitial) { mutableIntStateOf(parsedInitial.year.coerceIn(1990, 2035)) }
    var month by remember(show, parsedInitial) { mutableIntStateOf(parsedInitial.month.coerceIn(1, 12)) }
    var day by remember(show, parsedInitial) {
        mutableIntStateOf(parsedInitial.day.coerceIn(1, ExifDateTimeUtils.daysInMonth(year, month)))
    }
    var hour by remember(show, parsedInitial) { mutableIntStateOf(parsedInitial.hour.coerceIn(0, 23)) }
    var minute by remember(show, parsedInitial) { mutableIntStateOf(parsedInitial.minute.coerceIn(0, 59)) }
    var second by remember(show, parsedInitial) { mutableIntStateOf(parsedInitial.second.coerceIn(0, 59)) }

    val initialOffsetIndex = remember(show, initialOffset) {
        ExifDateTimeUtils.COMMON_OFFSETS.indexOf(initialOffset).takeIf { it >= 0 }
            ?: ExifDateTimeUtils.COMMON_OFFSETS.indexOf("+08:00").coerceAtLeast(0)
    }
    var offsetIndex by remember(show, initialOffsetIndex) { mutableIntStateOf(initialOffsetIndex) }

    val maxDays = ExifDateTimeUtils.daysInMonth(year, month)
    val clampedDay = day.coerceIn(1, maxDays)
    val formattedPreview = ExifDateTimeUtils.format(
        ExifDateTimeParts(year, month, clampedDay, hour, minute, second),
    )
    val selectedOffset = ExifDateTimeUtils.COMMON_OFFSETS[offsetIndex]

    WindowBottomSheet(
        show = show,
        title = if (isBatchMode) "批量时间设置" else "修改拍摄时间",
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isBatchMode) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    RadioButtonPreference(
                        title = "统一设时间",
                        summary = "为所选照片统一设置基准时间与时区",
                        selected = mode == TimeEditMode.SINGLE_SET || mode == TimeEditMode.SEQUENTIAL_INCREMENT,
                        onClick = { mode = TimeEditMode.SINGLE_SET },
                    )
                    RadioButtonPreference(
                        title = "从文件名自动提取时间",
                        summary = "支持 IMG_YYYYMMDD_HHMMSS、截屏命名与微信时间戳",
                        selected = mode == TimeEditMode.FROM_FILENAME,
                        onClick = { mode = TimeEditMode.FROM_FILENAME },
                    )
                }
            }

            if (mode != TimeEditMode.FROM_FILENAME) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "$formattedPreview  $selectedOffset",
                            style = MiuixTheme.textStyles.headline2.copy(
                                fontFeatureSettings = "tnum",
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MiuixTheme.colorScheme.primary,
                        )
                        Text(
                            text = "年 / 月 / 日 · 时 / 分 / 秒 · 时区偏移",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }

                // 日期滚轮
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NumberPicker(
                            value = year,
                            onValueChange = { newYear ->
                                year = newYear
                                day = day.coerceIn(1, ExifDateTimeUtils.daysInMonth(newYear, month))
                            },
                            range = 1990..2035,
                            label = { "${it}年" },
                            visibleItemCount = 3,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1.2f),
                        )
                        NumberPicker(
                            value = month,
                            onValueChange = { newMonth ->
                                month = newMonth
                                day = day.coerceIn(1, ExifDateTimeUtils.daysInMonth(year, newMonth))
                            },
                            range = 1..12,
                            label = { "${it.toString().padStart(2, '0')}月" },
                            visibleItemCount = 3,
                            wrapAround = true,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1f),
                        )
                        NumberPicker(
                            value = clampedDay,
                            onValueChange = { day = it },
                            range = 1..maxDays,
                            label = { "${it.toString().padStart(2, '0')}日" },
                            visibleItemCount = 3,
                            wrapAround = true,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // 时间与时区滚轮
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        NumberPicker(
                            value = hour,
                            onValueChange = { hour = it },
                            range = 0..23,
                            label = { it.toString().padStart(2, '0') },
                            visibleItemCount = 3,
                            wrapAround = true,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1f),
                        )
                        NumberPicker(
                            value = minute,
                            onValueChange = { minute = it },
                            range = 0..59,
                            label = { it.toString().padStart(2, '0') },
                            visibleItemCount = 3,
                            wrapAround = true,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1f),
                        )
                        NumberPicker(
                            value = second,
                            onValueChange = { second = it },
                            range = 0..59,
                            label = { it.toString().padStart(2, '0') },
                            visibleItemCount = 3,
                            wrapAround = true,
                            textStyle = MiuixTheme.textStyles.title3.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1f),
                        )
                        NumberPicker(
                            value = offsetIndex,
                            onValueChange = { offsetIndex = it },
                            range = 0..ExifDateTimeUtils.COMMON_OFFSETS.lastIndex,
                            label = { ExifDateTimeUtils.COMMON_OFFSETS[it] },
                            visibleItemCount = 3,
                            textStyle = MiuixTheme.textStyles.body1.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.weight(1.35f),
                        )
                    }
                }
            }

            Button(
                onClick = {
                    if (mode == TimeEditMode.FROM_FILENAME) {
                        onApplyBatchFilenameExtract()
                    } else {
                        onApplySingleTime(formattedPreview, selectedOffset)
                    }
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = "应用到待保存变更")
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
fun PrivacyCleanBottomSheet(
    show: Boolean,
    selectedPreset: PrivacyCleanPreset,
    onSelectPreset: (PrivacyCleanPreset) -> Unit,
    onConfirmClean: (PrivacyCleanPreset) -> Unit,
    onDismiss: () -> Unit,
) {
    WindowBottomSheet(
        show = show,
        title = "隐私清理",
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                RadioButtonPreference(
                    title = "仅清理位置信息",
                    summary = "移除 GPS 经纬度、海拔与定位时间戳",
                    selected = selectedPreset == PrivacyCleanPreset.LOCATION_ONLY,
                    onClick = { onSelectPreset(PrivacyCleanPreset.LOCATION_ONLY) },
                )
                RadioButtonPreference(
                    title = "仅清理时间信息",
                    summary = "移除拍摄/创建/修改时间及子秒（系统相册可能会回退到文件导入时间）",
                    selected = selectedPreset == PrivacyCleanPreset.TIME_ONLY,
                    onClick = { onSelectPreset(PrivacyCleanPreset.TIME_ONLY) },
                )
                RadioButtonPreference(
                    title = "位置 + 设备与软件信息",
                    summary = "移除 GPS、机身/镜头型号、序列号及处理软件信息",
                    selected = selectedPreset == PrivacyCleanPreset.LOCATION_AND_DEVICE,
                    onClick = { onSelectPreset(PrivacyCleanPreset.LOCATION_AND_DEVICE) },
                )
                RadioButtonPreference(
                    title = "清理全部元数据",
                    summary = "强制保留图片方向（Orientation）、ICC 色彩配置与 HDR 增益图",
                    selected = selectedPreset == PrivacyCleanPreset.ALL_METADATA,
                    onClick = { onSelectPreset(PrivacyCleanPreset.ALL_METADATA) },
                )
            }

            Button(
                onClick = {
                    onConfirmClean(selectedPreset)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = "标记清理并继续保存")
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
fun SaveModeBottomSheet(
    show: Boolean,
    canModifyOriginal: Boolean,
    selectedMode: SaveMode,
    onSelectMode: (SaveMode) -> Unit,
    onConfirmSave: (SaveMode) -> Unit,
    onDismiss: () -> Unit,
) {
    WindowBottomSheet(
        show = show,
        title = "选择保存方式",
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                RadioButtonPreference(
                    title = "修改原图（原地覆写）",
                    summary = if (canModifyOriginal) {
                        "自动记录元数据快照，支持在“历史”中一键撤销"
                    } else {
                        "当前含只读分享来源或不支持原地写的格式，已禁用"
                    },
                    selected = canModifyOriginal && selectedMode == SaveMode.MODIFY_ORIGINAL,
                    enabled = canModifyOriginal,
                    onClick = { onSelectMode(SaveMode.MODIFY_ORIGINAL) },
                )
                RadioButtonPreference(
                    title = "存为新图（导出副本）",
                    summary = "无损拷贝像素流并写入新元数据，保留原图不变",
                    selected = !canModifyOriginal || selectedMode == SaveMode.SAVE_AS_NEW,
                    onClick = { onSelectMode(SaveMode.SAVE_AS_NEW) },
                )
            }

            Text(
                text = "提示：Android 非 Root 环境下同步 EXIF、相册时间与文件修改时间；iOS 改时间定位走 PhotoKit 原地保留实况，修改任意 EXIF 建议存为新图。",
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )

            val effectiveMode = if (canModifyOriginal) selectedMode else SaveMode.SAVE_AS_NEW
            Button(
                onClick = {
                    onConfirmSave(effectiveMode)
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = if (effectiveMode == SaveMode.MODIFY_ORIGINAL) "确认修改原图" else "确认存为新图")
            }
            Spacer(modifier = Modifier.height(8.dp))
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
        title = "修改地理坐标（WGS-84）",
        summary = "EXIF GPS 标准使用 WGS-84 坐标系，纬度范围 -90~90，经度范围 -180~180。",
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TextField(
                value = latInput,
                onValueChange = {
                    latInput = it
                    errorMessage = null
                },
                label = "纬度 Latitude（例如 39.904200）",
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
                label = "经度 Longitude（例如 116.407400）",
                singleLine = true,
                textStyle = MiuixTheme.textStyles.main.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier.fillMaxWidth(),
            )
            errorMessage?.let { err ->
                Text(
                    text = err,
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.error,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = "取消",
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = "应用坐标",
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        val lat = latInput.trim().toDoubleOrNull()
                        val lon = lonInput.trim().toDoubleOrNull()
                        when {
                            lat == null || lat !in -90.0..90.0 -> {
                                errorMessage = "请输入有效纬度（-90.0 到 90.0）"
                            }
                            lon == null || lon !in -180.0..180.0 -> {
                                errorMessage = "请输入有效经度（-180.0 到 180.0）"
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
