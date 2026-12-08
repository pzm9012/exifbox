# PROGRESS.md — 当前进度与下一步

> 状态依据 2026-12-08 的源码检查与本地构建验证：**单测 201/201 通过（27 个测试类）、Debug APK 构建成功**（JDK 21 + Android SDK 37.2）；本次新增的 iOS 持久化与后台保活代码尚待本地 `compileKotlinIosArm64` 与 macOS 真机验证。三引擎转场、转场圆角、COUI 对话框按钮与选图页预取已真机（ColorOS，Find X6 Pro）确认；**真机写回与后台保活尚未验证**。更新本文件时请写清依据：代码 / 单测 / 模拟器 / 真机。

## 1. 验证状态

| 项 | 状态 | 说明 |
| --- | --- | --- |
| `:composeApp:testAndroidHostTest` | 通过 | 27 个测试类、201 个用例全部通过（2026-12-08，JDK 21） |
| `:androidApp:assembleDebug` | 通过 | `androidApp/build/outputs/apk/debug/androidApp-debug.apk` |
| `:composeApp:compileKotlinIosArm64` | 待复验 | 2026-12-07 通过；2026-12-08 新增 `IosHistoryStore` / `IosBackgroundTaskGuard` 后受容器离线限制未重跑，待本地复验 |
| iOS 链接与真机 | 无法在本机验证 | 需 macOS + Xcode，见 WORKFLOW |
| 真机写回/权限/格式 | 未验证 | 依赖下方清单逐项执行 |

## 1.1 本轮修复（审查问题闭环）

| 问题 | 处理 | 依据 |
| --- | --- | --- |
| iOS 分项清理报告成功但 GPS 仍在（ImageIO 合并不会删除标签） | 只清定位改走 `kCGImageMetadataShouldExcludeGPS`；清时间/设备/单条标签改 `merge = false` 整体替换 | 代码；`CGImageDestination.h` / QA1895；待真机回读验收 |
| iOS 定位写的是 XMP 字符串，读回要求 `NSNumber` | 改为写数值 + `*Ref` 半球，删除 `formatXmpGpsCoord` | 代码；待真机往返验收 |
| Android「全部元数据」只删固定清单 | 补 `ImageUniqueID`（展示 + 清理）；GPS 清单补齐 `GPSDestBearing/Distance(Ref)`、`GPSDifferential`、`GPSHPositioningError`；文档写明 IPTC 清不了 | `ExifTagCatalog` + 单测；`PROJECT.md` 2.4 |
| 撤销改写没动过的字段（iOS 覆盖相册日期、Android 可能删定位） | 写入时记录 `restoreScopes`，撤销按 `TIME/LOCATION/TAGS` 只恢复动过的分组；`locationReadable` 区分「没有」与「读不到」 | `MetadataPatchRestoreScopeTest`、`ExifEditorControllerTest.restoreOnlyReceivesScopesTouchedByTheBatch` |
| iOS 选择器在 `assetIdentifier` 非空但 `PHAsset` 缺失时把标识当路径读 | 以 `phAsset != null` 为分支，失败退回 `itemProvider` 临时副本 | 代码；待真机/有限权限验收 |
| 批量写入中途取消/异常丢历史，重试重复写 | 逐张记录结果，取消时先落历史与剩余选区再透传取消 | `ExifEditorControllerTest.cancellationDuringBatchWriteKeepsHistoryAndLeavesRemainingPhotos` |
| iOS 分享跳转失败后不补收，导入文件永不清理 | 主 App 启动/回前台扫描 `SharedImports/`，`NSUserDefaults` 去重，超 100 条按 FIFO 清理 | `IosSharedImportBridge.scanPendingImports` + `iosApp.swift`；未编译验证 |
| Android 8/9 首次另存缺写权限 | `requestWritePermission(assets, mode)` 按保存方式分流，失败文案区分 | `ExifEditorControllerTest.saveAsNewAlsoRequestsWritePermission` |
| Android 每次保存都弹授权框 | 先 `openFileDescriptor("rw")` 探测，已可写直接放行，只有写不了的才 `createWriteRequest` | 代码；待真机 |
| SAF 只读文档被当成可写 | `safDocumentSupportsWrite()` 查 `COLUMN_FLAGS & FLAG_SUPPORTS_WRITE`，请求授权与原地写判断都改用它 | 代码；待真机 |
| 相册深翻页每次重读前 N 页 | API 30+ 改走 `queryArgs` 的 `QUERY_ARG_LIMIT/OFFSET` 服务端分页，API 26-29 保留游标切片 | 代码；`LEARNINGS.md` C10；待真机 |
| 切文件夹时旧分页结果混入 | `loadGeneration` 令牌：换文件夹/刷新即作废在途请求，旧页直接丢弃 | 代码 |
| 空保存时分享导入被滞留 | `confirmSave` 无写入早退补 `drainPendingSharedImport()` | 代码 |
| `@Serializable` 依赖靠传递引入 | `libs.kotlinx.serialization.core` 显式声明到 `commonMain` | 构建通过 |

## 1.2 多引擎主题（Miuix / Material 3 Expressive / COUI，`feat/coui-theme`）

- **三引擎**：`Miuix 0.9.5-rc04`（默认）+ `Material 3 Expressive`（`compose.material3:1.13.0` + `material-color-utilities:6.1.0`）+ `COUI 2.1.0`（`coui-ui`/`coui-preference`/`coui-blur`），`ExifBoxTheme` 为唯一入口并桥接语义 token。
- **组件层与 M3E 适配**：新增 `AppComponents.kt`、`MaterialExpressiveComponents.kt`、`MaterialIcons.kt`，9 个页面统一走 `App*` 封装；M3E 支持 `LargeFlexibleTopAppBar`/固定顶栏、Segmented List（外 16dp / 内 4dp / 2dp 间距）、点击位置锚定 `DropdownMenuGroup` + `SelectableDropdownMenuItem` 高亮、带 ✓/× 图标的 `Switch`、整行水波纹 + `VirtualKey` 触感反馈、原生边缘拉伸回弹、`LinearWavyProgressIndicator` / `LoadingIndicator`、大号形变首页选图按钮与内置 Material Rounded 图标。
- **材质**：COUI 浅色与深色顶栏均接入 coui-blur `TopAppBarGlow`（捕获层先铺不透明 `backgroundWithCard` 消除着色器反预乘描边与深色灰带，交由 COUI 内置 `BarClipShape` 处理 24dp 渐隐溢出，编辑页已接滚动联动）；对话框开启 `materialStroke` 材质描边。窗口级毛玻璃未做（需要 OverlayDialog + `CouiScaffold` 宿主），对话框保持实心面板。
- **守卫**：`coui-blur` AAR minSdk 33 → `tools:overrideLibrary` 放行 + `isCouiMaterialSupported()`（Android 13+/RuntimeShader）守卫，低版本与 iOS 自动回退纯色。
- **iOS**：`MainViewController` 用 `NSUserDefaults` 持久化 `theme_style`/`theme_mode`/`enable_blur`/`enable_predictive_back`，与 Android 对齐（此前只存在内存）。
- **启动首帧**：`MainActivity.updateEdgeToEdge` 同时设置窗口背景，跟随强制浅/深色，消除主题与系统不一致时的反色闪屏。
- **主题设置与测试**：设置项重构为「界面风格（Miuix / Material / COUI）」「深浅模式」「启用 Monet 颜色」「动态颜色」「色彩风格（9 档，默认 TonalSpot）」「色彩规范（2021 / 2025，默认 2025）」，双端持久化并兼容旧配置迁移；`AppThemeBridgingTest` 与 `AppearanceDefaultsTest` 覆盖全部 9 × 2 组合回归测试。
- **已知边界**：导航转场/预测性返回仍用 `miuix-nav`；COUI 图标除 3 个原生项外继续用 `MiuixIcons.Symbol`，Material 使用轻量内置 `MaterialRoundedIcons`；`AppNumberPicker` 在 Material 下仍渲染 Miuix 滚轮（M3 无等价组件），Material 对话框为即时显隐（无进场动画）；首帧窗口底色统一走 `appearanceLaunchBackgroundArgb`（Miuix 白/#242424、COUI 灰/#000、Material `surfaceContainer`）；三 UI 库使 Debug APK 约 20.6 MB。
- **待真机**：3 引擎 × 明暗逐屏检查（Miuix `Text` 与 COUI/Material 的卡片/按钮/对话框按钮栏/下拉/数字选择器，Material 额外看分段列表圆角、下拉跟随点击位置、开关 ✓/× 与震感、顶栏折叠/固定、边缘拉伸形变）；顶栏滚动凝光与 pin 住顶栏的模糊观感；Android 12 及以下回退纯色；iOS 编译与 COUI/Material 材质可用性。

## 2. 里程碑总览

| 里程碑 | 状态 | 依据 |
| --- | --- | --- |
| M1 工程骨架与单图闭环 | 代码完成，构建与单测通过，待真机验收 | 工程、双端选图、工作台、编辑、隐私清理、双保存路径均已实现；Debug APK 可构建 |
| M2 批量、隐私清理与撤销修改 | 代码完成，待真机验收 | 批量时间四种模式、逐张写回、保存方式前置校验、撤销快照原子 JSON 持久化（100 批次 / 30 天）均已完成 |
| M3 平台边界加固 | 部分完成 | 双端批量后台保活（Android `dataSync` 前台服务 + iOS `beginBackgroundTask` 安全暂停）已完成待真机；`CoordTransform` 就绪但地图选点未做 |
| M4 分享入口与真机回归 | 入口完成，回归未做 | Android `ACTION_SEND` 与 iOS Share Extension 链路均已接通 |

## 3. 已完成（代码层面）

- **工程**：AGP 9.5.3 + KMP + Compose Multiplatform 1.13 + Miuix 0.9.5-rc04；`androidApp`（应用入口）与 `composeApp`（KMP 库、`withHostTest`）拆分；版本集中管理。
- **领域层**：`SaveMode` / `PrivacyCleanPreset` / `PhotoAssetRef` / `StructuredMetadata` / `RawMetadataTag` / `PhotoMetadataBundle` / `MetadataPatch` / `SaveResult` 与两个平台接口；`CoordTransform`（WGS-84 ↔ GCJ-02）、`ExifDateTimeUtils`（解析/闰年/时区偏移/epoch/墙钟秒偏移）、`FilenameTimeParser`（标准命名/截屏/微信）。
- **批量时间（本次新增）**：
  - `BatchTimePlanner` 支持四种模式：统一设置、相对偏移（天/时/分/秒，可负向）、按序递增（基准 + 每张 N 秒）、按文件名逐张提取。
  - 无法计算时间的照片进入 `skippedAssetIds`，保存时跳过并在结果里汇总；不再只处理首张。
  - 保存时逐张生成 `MetadataPatch`（保留隐私清理、Tag 覆盖等其他待保存项），`ExifDateTimeUtils.addSeconds` 处理跨日/跨月/闰年。
- **保存方式前置校验（本次新增）**：`PlatformExifRepository.supportsInPlaceExifEdit` + `WorkbenchUiState.canModifyOriginalForEdit`，iOS 在非纯时间/定位编辑时置灰「修改原图」；Android HEIC 另存返回 `ANDROID_HEIC_WRITE_UNSUPPORTED`，不再走必然失败的写入路径。
- **保存语义（本次修复）**：
  - 批量时间不再强行打开 `syncAllTimeFields`，尊重工作台的「同步全部时间信息」开关。
  - 时间未匹配的照片不会整张丢弃：定位、隐私清理、原始 Tag 等其他修改照常写入；完全没有变更的照片才跳过。
  - 部分失败时只保留失败项在选区、同时保留时间规则与其他待保存修改，重试不会重复写已成功的照片；跳过张数计入保存状态消息（只写不读的 `lastSaveResults` 与 `SKIPPED` 结果码已删除）。
  - 按序递增部分失败后会把失败项的目标时间冻结为 `batchTimeRetryTargets`，重试不会从 0 重新编号、与已成功照片撞时间。
  - 失败项保持原 bundle、成功项移出选区，部分失败时不再整批 `readMetadata`，避免多余的磁盘/iCloud I/O。
  - `inPlaceDisableReason()` 统一给出「修改原图」被禁用的具体原因（只读来源/格式、动态照片全清、iOS 非时间定位编辑），保存弹窗直接展示。
- **Android**：
  - 自建 Miuix 三列相册网格（`MediaStore` 真实 URI + Coil 3 缩略图），三档读权限（`READ_MEDIA_IMAGES` / `READ_EXTERNAL_STORAGE`≤32 / `ACCESS_MEDIA_LOCATION`）。
  - `ExifInterface` 结构化与原始 Tag 读取；`setRequireOriginal` 保留 GPS 原值。
  - 原地写：`openFileDescriptor("rw")`；API 30+ `createWriteRequest`、API 29 `RecoverableSecurityException` 重试；写后同步 `DATE_TAKEN` / `DATE_MODIFIED` / `lastModified`。
  - 另存新图：字节拷贝到临时文件 → 改元数据 → `IS_PENDING=1` 插入 → 写流 → `IS_PENDING=0`；失败删除占位记录。
  - 红线：RAW 拒绝、HEIC 拒绝原地、Motion Photo 拒绝原地 `ALL_METADATA`、只读 URI 拒绝原地；隐私清理后恢复 `Orientation` / `ColorSpace`。
- **iOS**：
  - `PHPickerViewController` 选图与 `PHImageManager` 缩略图。
  - 双写回路径：仅时间/定位走 `PHAssetChangeRequest`；其他改动走 `CGImageDestinationCopyImageSource` + `PHAssetCreationRequest`；全清前备份并恢复 `PROTECTED_IOS_KEYS` 全部 6 项（Orientation/ColorSpace/PixelX/PixelY/ImageWidth/ImageLength），备份清单与写保护判断同源。
  - iCloud：`networkAccessAllowed=true` + 进度回调 + 取消请求；读取失败给出网络提示。
  - Share Extension（纯 Swift）→ App Group `SharedImports` → `exifbox://import` → `IosSharedImportBridge`；导入项 `canModifyOriginal=false`。
- **UI**：单页工作台（顶部信息条 + 时间/位置/参数三卡 + 底部操作栏）、Miuix `TopAppBar` 大标题（展开左上、滚动收起为居中标题）、`NumberPicker` 时间、坐标编辑弹窗、原始 Tag 列表（分组折叠、搜索、仅看已改、diff 高亮、单条编辑/删除/还原）、批量时间 sheet（四种模式 + 负向偏移滚轮 + 递增步长）、隐私清理 sheet、保存方式 sheet、历史页（批次撤销、冲突拦截、右上角清除按钮与二次确认弹窗）、Android 分享意图与 iOS 分享事件接入。
- **测试**：`AndroidExifUtf8Test`(6) / `AppearanceDefaultsTest`(3) / `AppStringsTest`(2) / `AppThemeBridgingTest`(9) / `BatchTimePlannerTest`(12) / `BatchWriteTest`(5) / `CoordTransformTest`(3) / `ExifClonePlannerTest`(5) / `ExifDateTimeUtilsTest`(8) / `ExifEditorControllerTest`(58) / `ExifTagCatalogAndroidParityTest`(3) / `ExifTagCatalogTest`(6) / `FilenameTimeParserTest`(4) / `FormatHelpersTest`(3) / `GalleryPagingTest`(9) / `HistoryBatchFactoryTest`(4) / `HistoryStoreTest`(3) / `ImageFormatCatalogTest`(5) / `MetadataPatchRestoreScopeTest`(5) / `MetadataPatchTest`(10) / `PhotoAssetRefTest`(2) / `PhotoPickerDefaultsTest`(3) / `RestoreTagSelectorTest`(6) / `SavePlannerTest`(8) / `SharedImportPathGuardTest`(2) / `WorkbenchStateTest`(13) / `XmpCleanerTest`(4)，共 201 例（27 类）。
- **SAF 原图读写（2026-12-05）**：系统文件选择器返回的 `media.documents` URI 会还原成真实 MediaStore URI（`resolveDocumentMediaStoreUri`），读原图前按 `ACCESS_MEDIA_LOCATION` 走 `setRequireOriginal`，写入时按需 `createWriteRequest` 弹窗授权（设置页可选；当前默认照片入口已切换为应用内置选择器）。
- **保存方式记忆（2026-12-05）**：设置页「保存方式」可选 修改原图 / 存为新图 / 每次询问，`SaveModePreference` + `SaveModePreferenceDefaults` 持久化；保存弹窗里的「记住选择」直接写入同一偏好。
- **时间弹窗键盘输入（2026-12-05）**：点大号时间文本切到键盘输入，`ExifDateTimeUtils.parseFlexible` 兼容 `-` `:` `/` `.` 分隔与省略秒；非法日期（2 月 30 日、1899/2101、24:00）拒绝提交。
- **中文 EXIF（2026-12-05）**：读路径按 `UTF-8 → UTF-16 → GB18030` 探测解码（XMP 同样走字节），`UserComment` 先剥 8 字节字符集头；写入时用反射把 STRING 条目替换为 UTF-8 字节。作者/软件/XMP 里的中文不再显示成 `??????`（见 LEARNINGS B8）。
- **照片查看器与顶栏模糊（2026-12-05）**：全屏查看器支持双击/双指缩放与翻页，手机编辑页缩略图可点开；8 个页面顶栏统一 `BlurredTopBarBox` 毛玻璃（`isRuntimeShaderSupported()` 守卫，见 LEARNINGS A13）；设置页新增界面风格、主题明暗、模糊、预测性返回开关。
- **内置选择器分页与权限降级（2026-12-05）**：相册按页增量加载（`PlatformGallerySource.DEFAULT_PAGE_SIZE`，滚到底自动续页，没有总量上限），文件夹清单通过 `loadGalleryFolders()` 向 MediaStore 全量查询并显示张数，选中后按 `bucketId` 重新分页；分页/合并/文件夹拼接抽到 `GalleryPaging` 并有单测；支持 Android 14 部分授权（`READ_MEDIA_VISUAL_USER_SELECTED`）；权限被永久拒绝时给出「去设置」入口。
- **移除时区编辑能力（2026-12-05）**：产品决定不提供时区修改，`MetadataPatch.newOffsetTime`、`BatchTimePlan.offsetTime`、`COMMON_OFFSETS`、时间弹窗偏移列与两端 `OffsetTime*` 写入全部删除；`OffsetTime*` 只读，换算统一用 `currentUtcOffsetMinutes()`（设备当前时区），文件名时间戳解析也用它。
- **克隆 EXIF（2026-12-05）**：照片编辑页菜单首位新增「克隆 EXIF」二级页（`CloneExifScreen` + `ExifClonePlanner`），支持选择目标照片（校验不能与原照片相同，展示可读路径）、按项懒加载 EXIF 勾选列表（默认全选、勾选状态上提至 Controller 防丢失，自动排除方向/色彩空间/宽高/XMP/时区，位置项注明仅经纬度）、顶栏对勾应用；原图克隆前落盘快照进 `historyBatches` 并在历史页带「克隆」小字标签支持一键撤销；iOS 端仅时间/位置克隆放开原地快速写入。
- **中英多语言支持（2026-12-05）**：新增 `i18n` 模块（`AppLanguage` / `AppStrings` / `ZhStrings` / `EnStrings`），中文系统语言展示中文，其余非中文语言自动切换为英语，覆盖全部页面、弹窗、控制器状态/Toast 与 Android/iOS 平台错误提示。
- **冗余实现收敛（2026-12-05）**：
  - 新增 commonMain `ExifTagCatalog` 作为 GPS/TIME/DEVICE/PROTECTED/READ_ONLY 标签裸名唯一来源，Android/iOS 仓储与 `ExifClonePlanner` 全部改为引用目录；**修复两端清单漂移**：iOS「位置」清理补齐 12 项缺失 GPS 标签（含 GPSDest 目的地坐标、GPSSatellites/Status/DOP 等）、「时间」清理补齐 3 个 SubSec；iOS 全清备份清单与 `PROTECTED_IOS_KEYS` 统一（新增恢复 tiff:ImageWidth/ImageLength）。
  - `confirmSave` / `restoreBatch` 补上与克隆路径一致的取消透传 + 未预期异常兜底（此前写入协程抛异常会把 `isProcessing` 永久卡死）；写入体抽为 `executeSaveWrites`。
  - 「iOS 仅时间/定位可原地」判定去重：`WorkbenchState.hasNonTimeEdits` 改由 `MetadataPatch.hasMetadataEdits()/isTimeOrLocationOnly()` 推导，不再逐字段重复枚举。
  - 顶栏返回按钮样板抽取 `BackNavigationIcon`，8 个 Screen 统一引用；`VIEWER_MAX_PIXEL_SIZE` 上提 commonMain 双端共用。
  - 死代码与依赖清理：删除 `PrivacyCleanPreset` 枚举与 `MetadataPatch.privacyPreset`（UI 全走 `PrivacyCleanOption` 多选，`privacyPresetLabel` 更名 `privacyCleanLabel`）、`MainViewController` 参数化死路径、`formatEpochMillisTo*` 的 UTC 默认参数；移除 composeApp 未用的 `androidx-activity-compose` 与 `kotlinx-serialization-json`（后者由 miuix-nav 传递提供，构建已验证）、`coil-compose` 归位 androidMain。
  - 依据：代码 + 单测 91/91（新增 `ExifTagCatalogTest` 语义守护 5 例 + `ExifTagCatalogAndroidParityTest` 常量对齐 3 例 + 保存异常恢复 1 例）+ Debug APK 构建成功；**iOS 未编译验证**（清单派生改动需 macOS 过编译，隐私清理语义需真机复核）。

## 4. 部分完成与缺口（重要）

按影响排序，修完请把对应条目移到上面的「已完成」并注明验证方式。

1. **撤销历史单张撤销与 Before/After 对比缺失**：批次级持久化与 100 批次 / 30 天清理已完成，但历史页暂仅支持整批撤销，未提供单张撤销与修改前后对比视图。
2. **Android HEIC 仍不可写**：现在会在保存前返回 `ANDROID_HEIC_WRITE_UNSUPPORTED`（不再走必然失败的路径），但功能本身缺失，需要 Exiv2/Rust 才能读写 HEIC 容器；当前只能查看，或改用 iOS 端另存。
3. **批量文件名提取没有逐张预览页**：应用规则时只提示「N 张将跳过」，保存结果里再汇总；尚缺类似相机导入的确认列表（逐张显示解析出的时间、可勾选跳过）。
4. **位置无地图**：只有经纬度文本输入与展示；`CoordTransform` 无调用方；迷你地图与全屏拖选未做，GCJ-02 展示/回写未接。
5. **真机保活与大批量回归待验证**：Android `BatchProcessingService`（> 20 张）与 iOS `beginBackgroundTask` 代码已接入，尚需 100+ 张切后台真机验证。
6. **iCloud 进度未上屏**：仓库层有 `onCloudDownloadProgress`，`WorkbenchUiState.cloudDownloadProgress` 有字段，但 UI 没有进度条与取消入口。
7. **查看器平移边界按容器算**：`PhotoViewerScreen.clampOffset` 用容器尺寸而非 Fit 后的图片显示尺寸，竖图/长图放大后能把照片拖出留白；需要把图片宽高传进查看器才能修准。
8. **工程化缺口**：无 release 签名/混淆/CI；无 iOS 自动化构建；`.gitignore` 已覆盖常见产物。

## 5. 已知风险

- **Miuix 处于 rc**：`WindowBottomSheet`、`NavDisplay`、`NumberPicker` 的 API 与行为可能在升级时变化，升级需逐屏回归。
- **单测覆盖不到写回**：权限、MediaStore、PhotoKit 全部靠真机；模拟器结果不可信。
- **Motion Photo**：目前只做拦截，未验证「字节拷贝另存」是否完整保留尾部视频流，需要样本真机测试。
- **不提供时区编辑**：`OffsetTime*` 只读，改时间后相册排序按设备当前时区换算；跨时区照片仍可能有偏移，用户只能通过改「拍摄时间」本身来补偿（产品决定，见变更记录）。
- **相册分页**：API 30+ 走 `queryArgs` 的 `QUERY_ARG_LIMIT/OFFSET` 服务端分页（不支持时自动回退游标切片，见 LEARNINGS C10）；两条路径都按「行位置」跳过，`GalleryPaging.nextOffset` 以原始页大小推进而不是去重后的张数。**已知边界**：翻页期间如果前面已加载的照片被删除，后续行整体上移，下一页会跳过一张（`distinctBy` 只能去重、补不回被跳过的照片）；彻底解决要做 `DATE_TAKEN + _ID` 键集分页，作为后续优化项。真机（HyperOS / AOSP 各一）需确认翻页不重复、不跳张。
- **iOS 能力落差**：非时间/定位编辑已在保存方式里前置禁用「修改原图」，但写入历史仍只能撤销时间与定位（PhotoKit 能力所限）。
- **撤销语义**：iOS 撤销无法回滚 EXIF Tag 层面；文案与实现要对齐。

## 6. 下一步建议（按优先级）

1. **撤销历史真机验收与增强（M2 体验完善）**
   - 批次级原子 JSON 持久化（100 批次 / 30 天）与历史页一键清除已落地；真机验收杀进程重启恢复、撤销后排序还原、原图删除报错与清空落盘。
   - 后续按需补充单张撤销与 Before/After 对比视图。
2. **批量时间真机验证与预览页**
   - 按 WORKFLOW §5.7 验证四种模式；补文件名提取的逐张确认列表与失败明细导出。
   - 验收：20 张微信导出照片按序号递增后相册排序正确；单张失败不影响其余。
3. **地图与坐标系**
   - 位置卡迷你地图 + 全屏拖选；展示走 GCJ-02，回写逆变换；中国大陆边界判断。
   - 验收：同一坐标在 WGS-84 存储与 GCJ-02 展示间往返误差在可接受范围（现有单测为基准）。
4. **后台保活真机验收与汇总增强**
   - Android `BatchProcessingService`（> 20 张 `dataSync` 前台服务）与 iOS `beginBackgroundTask` 安全暂停已落地；需在真机验收 100+ 张切后台不中断与暂停恢复，后续按需补充失败明细导出。
5. **Android HEIC 能力收敛**
   - 评估 Exiv2 / Rust UniFFI 接入成本；在接入前把 HEIC 入口在选图页就标注「仅查看」。
6. **执行真机回归矩阵**（见 PROJECT §6），把结果回填到本文件第 1 节。

## 7. 变更记录

- 2026-12-04：文档重构为 `AGENTS.md` + `docs/{PROJECT,CONVENTIONS,WORKFLOW,PROGRESS,LEARNINGS}.md`；原 `docs/PLAN.md` 与 `docs/DEVELOPMENT.md` 的内容已迁入本套文档并删除，避免双份事实源。
- 2026-12-04：完成批量时间四种模式与逐张写回、保存方式前置校验、Android HEIC 明确报错；新增 `BatchTimePlanner` 与 10 个单测用例（21 例，尚未运行）。
- 2026-12-04：本地验证通过——`:composeApp:testAndroidHostTest` 21/21、`:androidApp:assembleDebug` 成功（APK 约 13.3 MB）；构建目标提升到 JVM 21（需 JDK 21）。
- 2026-12-04：修复批量时间保存语义问题——尊重「同步全部时间字段」开关、跳过项保留其他编辑、部分失败只保留失败项、补全禁用原因与跳过结果；时间弹窗支持单张偏移/文件名提取、偏移方向改为「提前/推后」并阻止 0 秒提交。单测 25/25 通过。
- 2026-12-04：修复单张重开时间弹窗丢失模式、仅切换同步开关误点亮保存、按序递增部分失败重试撞时间；0 偏移按钮显式禁用，部分失败不再整批重读元数据。单测 28/28 通过。
- 2026-12-04：全仓库代码审查修复（9 项）：
  - **Android 撤销完整化**：`INSPECTED_TAGS` 补齐 XMP、SubSec*、ImageDescription、WhiteBalance、Metering、Subject、GPS 文本类辅助标签，XMP 快照改为可写——隐私清理后撤销不再永久丢失这些字段。MakerNote / GPSVersionID / GPSProcessingMethod / GPSAreaInformation 属二进制或未定义格式，字符串回写会破坏原始字节，明确不纳入快照（仍参与隐私清理）。
  - **API 26-28 写权限**：清单补 `WRITE_EXTERNAL_STORAGE`（maxSdk 28），`AndroidWritePermissionHost` 新增 `requestLegacyWriteStoragePermission`，`requestWritePermission` 对 26-28 发起运行时申请，不再无条件返回 true。
  - 可写 MediaStore URI 判定收敛为伴生对象单一实现（MainActivity 复用）；RAW/HEIC/MIME 映射收敛到 commonMain `ImageFormatCatalog`（同时修复导入桥缺 nef/raw 漂移）。
  - 读路径错误可区分：选图页查询异常改为错误卡片 + 重试；`readMetadata` 回退流纳入 runCatching；加载失败张数与原因写入状态栏。
  - iOS 仅时间/定位快速路径纳入 runCatching 统一返回 SaveResult；CIPA 扩展字段（LensModel 等）对齐 `exifEX:` 命名空间。
  - 保存编排抽为 commonMain 纯函数 `SavePlanner`（逐张组装 + 重试冻结），新增 `SavePlannerTest`；时间弹窗年份范围放宽到 1900..2100 与解析层一致。
  - 验证状态：已在本地验证 `:composeApp:testAndroidHostTest` 34/34、`:androidApp:assembleDebug` 成功（JDK 21）；API 26-28 写授权与撤销恢复范围仍需真机回归。
- 2026-12-04：统一标题栏——Manifest 改用 NoActionBar 主题（含夜间），工作台/选图/原始数据/历史四页改用 Miuix `TopAppBar` 大标题 + `MiuixScrollBehavior`，展开时左上大标题、滚动收起为居中标题；Debug APK 构建通过。
- 2026-12-04：修复非 macOS 主机 Android Studio Sync 的 cinterop 元数据索引缺失（`FileNotFoundException`）：配置阶段为 apple/ios/native source set 补 `[]` 占位文件，macOS 不写入、仍用 transform 生成的真实内容；单测 28/28、APK 构建通过。
- 2026-12-04：主界面精简与设置入口——空态只保留一张选图卡片；右上角移除选图按钮，改为「更多」菜单（设置 → 关于）；默认主题改为跟随系统深浅色 + 蓝色（动态取色保留为候选）；新增 `AppInfo`、设置页/关于页路由。单测 34/34、APK 构建通过。
- 2026-12-04：适配 edge-to-edge 手势提示线（底部操作栏与各页列表补 `navigationBarsPadding`）；Android 13+ 默认系统照片选择器，设置页新增「照片选择器：系统/应用」并持久化（SharedPreferences），低版本默认应用内相册。单测 34/34、APK 构建通过。
- 2026-12-04：UI 细节调整——列表小标题内边距与卡片文字左对齐（`insideMargin` start 16dp）；设置页照片选择器改为二级下拉菜单；底部操作栏去掉实底背景、按钮改透明镂空。单测 34/34、APK 构建通过。
- 2026-12-04：品牌与包名迁移——应用显示名改为 ExifBox（Android label、iOS CFBundleDisplayName、分享扩展、关于页），Android applicationId / iOS Bundle / App Group 统一为 `com.fmyron.exifbox`，Kotlin 源码包同步迁移为 `com.fmyron.exifbox`。单测 34/34、APK 构建通过。
- 2026-12-04：质量审查修复——iOS URL Scheme 改为 `exifbox://import`，避免新旧版本抢同一 Scheme；系统选择器启动失败回落到系统文件选择器；选择器默认值与编解码抽到 `PhotoPickerDefaults` 并补 5 个单测；`PhotoPickerOptions` 移到 ui/settings 并删除未用能力位；Android label 改用 `@string/app_name`；Android 主题、iOS 工程/entitlements/Swift 入口统一为 ExifBox；SmallTitle 收敛为 `SectionTitle`；版本号改由平台构建配置注入（Android `BuildConfig.VERSION_NAME` / iOS `NSBundle`），删除 `AppInfo.VERSION` 重复源。单测 39/39、APK 构建通过。
- 2026-12-04：导航与编辑流程重构——首页标题改为 ExifBox，选图后进入照片编辑二级页；编辑页左上返回、右侧撤销/恢复，菜单含「添加照片 / 设置」，保存按钮在右上角；返回时若有未保存修改弹出「取消 / 放弃」灰色按钮确认框；`WorkbenchUiState` 增加撤销/重做栈（编辑操作统一走 `applyEdit`）；设置新增「系统文件选择器」模式（`PhotoPickerMode.DOCUMENTS`）；编辑页底部操作栏移除，隐私清理改为卡片入口。单测 43/43、APK 构建通过。
- 2026-12-04：设置页排版——照片选择器改用 `OverlayDropdownPreference(showValue = true)`，当前值显示在右侧；关于行去掉副标题，仅保留右侧 `v0.1.0` 版本号。单测 43/43、APK 构建通过。
- 2026-12-04：照片编辑页顶栏调整——删除页面标题、按钮间距改为 8dp、保存改为统一保存图标；修复系统照片选择器/文件选择器文件名显示为数字 ID 的问题（优先 `PickerMediaColumns.DISPLAY_NAME`，数字 ID 不再作为文件名）。单测 43/43、APK 构建通过。
- 2026-12-04：设置页恢复 Miuix 默认分组排版（`SmallTitle` 默认 28/8 边距 + 卡片 horizontal 12 / bottom 12，不再用等宽的自定义 `SectionTitle`）；照片选择器文件名继续加固：尝试 `MediaStore.getMediaUri` 与 `PickerMediaColumns.DATA`，按 basename 拒绝数字 ID。单测 43/43、APK 构建通过。
- 2026-12-05：拉取上游三个提交（`cee10ec` 间距/弹窗样式 + 分享排队 + Controller 单测、`f8faf36` 主题模糊/选择器/照片查看器、`1a3ecf5` SAF 读写/保存方式记忆/时间键盘输入/中文 EXIF）。注意：上游 **force-push 重写了历史**，本地旧提交 `e53afd7` 是 `cee10ec` 的子集，已备份为分支 `backup/local-e53afd7` 后硬重置到 `origin/main`。验证：单测 54/54、APK 13.0 MB。
- 2026-12-05：代码审查修复（8 项）：
  - **恢复时间弹窗的时区偏移**：`1a3ecf5` 删掉了时区滚轮但留下「UI 传空、控制器仍收 offset」的半截契约，`OffsetTime*` 永不写入、`COMMON_OFFSETS` 变成死代码。当时先恢复了偏移列；随后按产品决定**整体移除时区能力**，见下一条。（依据：代码 + 单测）
  - **相册权限永久拒绝不再死路**：`requestReadPermission()` 返回值参与判断，被拒后提示「系统已拒绝」并给「去设置」入口（`PlatformGallerySource.openAppSettings`）。（500 张上限提示已在本轮改为真分页，见下条。）
  - **iOS 查看器大图降采样**：文件型资产改用 ImageIO 缩略图（`CGImageSourceCreateThumbnailAtIndex`，上限 2048 边长），PhotoKit 走 `PHImageRequestOptionsResizeModeExact`，不再全尺寸解码 + 全尺寸 JPEG 往返。**iOS 未编译验证。**
  - **iOS 不再显示死菜单**：「用其他应用打开」由 `PlatformPhotoPicker.supportsOpenWithOtherApp` 能力位控制，iOS 隐藏；Android 无查看器时提示而非静默。
  - **重命名失败不再静默成功**：`renameMediaToShootingTime` 返回 `RenameOutcome`，失败/无法解析时间写入 `SaveResult.warningMessage`，Controller 汇总到状态栏与 Toast。
  - **Android 查看器清晰度**：`highResolution` 现在真的按 2048 边长构造 Coil `ImageRequest`，不再只切背景色。
  - **状态一致性**：换一批照片或撤销隐私清理后，隐私弹窗勾选复位（`DEFAULT_PRIVACY_OPTIONS`）；批量模式不再在组合期遍历全部照片算重命名预览，标题改为通用文案。
  - **可取消性/文案**：选图页 `catch (Throwable)` 先重抛 `CancellationException`；手动时间错误提示改为「日期或时间不合法（需在 1900–2100 范围内）」并抽常量，重复的解析/赋值逻辑收敛为 `toManualInputText()`。
  - 验证状态：`:composeApp:testAndroidHostTest` 54/54、`:androidApp:assembleDebug` 成功（JDK 21）；iOS 与真机项见第 1 节。
- 2026-12-05：按产品决定**彻底移除时区能力（含契约）**——删除 `MetadataPatch.newOffsetTime`、`BatchTimePlan.offsetTime`、`ExifDateTimeUtils.COMMON_OFFSETS`、时间弹窗偏移列与 `initialOffset` 参数，Android / iOS 都不再写 `OffsetTime*`；新增 `currentUtcOffsetMinutes()`（expect/actual）承担「墙钟 ↔ 时间戳」换算，文件名时间戳解析与「相册显示时间」展示也改用它。`OffsetTime*` 降级为只读标签，仍参与隐私清理与撤销快照（`rawTagOverrides`）。依据：代码 + 单测；`BatchTimePlannerTest` / `WorkbenchStateTest` / `ExifEditorControllerTest` 已同步。
- 2026-12-05：**修复中文 EXIF 显示成 `??????`**——读路径改为按 `UTF-8 BOM → UTF-16 BOM → UTF-16 零字节分布 → 严格 UTF-8 → GB18030` 探测解码，XMP 走同一字节路径，`UserComment` 先剥 8 字节字符集头再按 UTF-16BE/LE（按汉字命中率挑端序）解码；`UserComment` 标记为不可写回（`NON_ROUNDTRIP_TAGS`），避免撤销时写坏带头字段。新增 `AndroidExifUtf8Test` 的 GBK / UTF-16 / UserComment 用例（共 5 例）。依据：代码 + androidHostTest。
- 2026-12-05：**修复内置相册 500 张上限（缺口 7）**——`PlatformGallerySource` 改为分页接口（`limit` / `offset` / `bucketId`，每页 `DEFAULT_PAGE_SIZE = 120`），Android 侧**不把 `LIMIT/OFFSET` 拼进 `sortOrder`**（HyperOS 会抛 `Invalid token LIMIT`），改为查询后在游标上跳过 `offset` 行、只读 `limit` 行；`BUCKET_ID` 参与投影；新增 commonMain `GalleryPaging`（`append` / `folders` / `withAllFolder` / `filter`）与 `GalleryPagingTest`（7 例），选图页滚到底部自动续页、失败可重试。依据：代码 + 单测；真机翻页仍需回归（见已知风险）。
- 2026-12-05：**修复文件夹下拉只列部分相册**——新增 `PlatformGallerySource.loadGalleryFolders()`，Android 只查 `BUCKET_ID` + `BUCKET_DISPLAY_NAME` 两列并累加张数，下拉显示「名称（张数）」且「全部照片」显示可访问总数；选中文件夹后按 `bucketId` 重新从第一页分页（不再在已加载集合里过滤），跨相册多选保持不变。平台接口为空时退回 `GalleryPaging.withAllFolder` 的推导逻辑。依据：代码 + 单测（`GalleryPagingTest` 新增 2 例）；真机待确认。
  - 本轮验证：`:composeApp:testAndroidHostTest` 105/105、`:androidApp:assembleDebug` 成功（JDK 21）；iOS 未编译验证。
- 2026-12-05：**冗余实现收敛（清单漂移修复 + 保存异常兜底 + 样板/死代码清理）**——GPS/TIME/DEVICE/PROTECTED/READ_ONLY 标签清单上提 commonMain `ExifTagCatalog`，两端仓储与克隆排除全部改引用：iOS 位置清理补齐 12 项缺失 GPS 标签、TIME 清理补齐 3 个 SubSec、全清备份清单与 `PROTECTED_IOS_KEYS` 统一；`confirmSave`/`restoreBatch` 补取消透传与未预期异常兜底（修 `isProcessing` 可能卡死）；`hasNonTimeEdits` 改由 `MetadataPatch` 原语推导；抽 `BackNavigationIcon` 替换 8 处顶栏样板；删除 `PrivacyCleanPreset`/`privacyPreset`/`MainViewController` 参数化死路径/UTC 默认参数；移除 composeApp 未用的 activity-compose 与 serialization-json、coil 归位 androidMain。依据：代码 + 单测 91/91 + Debug APK 构建成功；iOS 未编译验证。
- 2026-12-06：**Material 3 Expressive 提交的审查修复（P1/P2）**——
  - 文档归位：CONVENTIONS §5 改「三引擎」并补 Material 配色链路与边界（`AppNumberPicker` 仍用 Miuix、Material 对话框即时显隐、首帧底色同源）；LEARNINGS 编号恢复 G7→G8→G9 顺序，G7 结论扩到 Material 的 `surfaceContainer`；PROGRESS 计数/待真机/测试清单按实测更新（114 例 / 20.74 MB）。
  - 首帧底色：`MainActivity.updateEdgeToEdge` 改用 `appearanceLaunchBackgroundArgb(config, systemDark)`，Material 取生成的 `surfaceContainer`，修冷启动闪一帧色差；新增回归测试。
  - 死代码：删除生产零调用的 `toCouiColorSchemeMode` / `effectiveCouiColorSpec` / `toCouiPaletteStyle` / `effectiveMaterialColorSpec`；`seedKeyColor()` 接回 Miuix 分支，避免「测试保护没人用的函数」。
  - 性能：`rememberPlatformDynamicSeedColor` 加 `remember(context, isDark)`，动态配色不再每次重组重算。
  - 观感：Material 增加 `animateAsState()` 逐色 spring 过渡；`AppTopAppBar(color = …)` 在 Material 下生效（毛玻璃时仍透明）；`SelectPhotosCard` 抽共享内容骨架、卡片圆角改用 `appCardCornerRadius()`（24dp → 16dp）。
  - 测试：9×2 由「primary 透传」升级为「角色不撞色 + Monochrome/Expressive 色度对比 + COUI 底色/文字不撞色」。
  - 依据：`:composeApp:testAndroidHostTest` 114/114、`:androidApp:assembleDebug` 成功（20.74 MB）、`:composeApp:compileCommonMainKotlinMetadata` 通过；**iOS 与真机未验证**。
- 2026-12-06：**修内置选择器转场卡顿（真机验证通过）**——四个对照实验定位：① 该页转场改 `NavTransitions.None` 后完全顺滑；② Miuix 关顶栏模糊仍顿；③ 数据提交拆成三次（照片/文件夹/预取）更顿；④ 合并回一次与原来无差别。结合源码核对（默认 `enableCornerClip` 半径 0 时 `absoluteSquircleClip` 直接返回、scrim 为纯色层），确认成本是「滑入期间每帧同时绘制两页重内容」。最终做法：提交数据前 `awaitNavigationSettled()` 等转场**完全停稳**（`isRunning == false`，`withFrameNanos` 轮询 + 800ms 超时兜底），滑入期间只保留顶栏 + 加载指示，真实网格在停稳后一次性组合。转场本身沿用全局默认（`NavTransitions.MiuixDefault`，程序化 500ms tween）——**接受内容比"边滑边出"晚这一段**。三条提速尝试均按产品决定否决：骨架屏（只换观感）、阈值提前放行（重帧回落到动画尾段）、该路由单独 280ms 短转场（破坏全局转场一致）。保留网格常驻/覆盖层/浮层确认栏与「文件夹与首屏并发查、一次性提交」。另加**进页前预取**：点「选择照片」时宿主 `scope.async` 发起首屏 + 文件夹查询，选图页挂载后 `Deferred.await()` 复用结果（消费一次即置空），避免重复查询；收益只在大相册（查询慢于转场）时可见。行为不变项：分页 offset/`endReached` 语义、部分权限提示、错误重试、跨相册多选、大字体预留。依据：**ColorOS 真机（Find X6 Pro）逐版对照** + 单测 114/114 + APK 构建成功（见 LEARNINGS H1）。
- 2026-12-06：**COUI 主题独立转场**——新增 `app/ThemeTransitions.kt`，`NavDisplay(transition = rememberThemeRouteTransition())`：COUI 用 `CouiRouteTransition`（新页整页滑入、不缩放；被覆盖页仅 1/4 宽度视差、不做 alpha 淡出以省一层全屏合成；程序化转场 300ms `COUIMoveEaseEasing`），Miuix 继续用 `NavTransitions.MiuixDefault`。返回手势与预测性返回未变（`dismissDirection` 仍为 `None`）。依据：**ColorOS 真机（Find X6 Pro）确认手感符合预期** + 单测 114/114 + `assembleDebug` 成功。
- 2026-12-06：**Material 主题独立转场**——`ThemeTransitions.kt` 增加 `MaterialRouteTransition`：fade-through 几何（新页自下方 12dp 淡入 + 0.92→1 放大、无水平位移；被覆盖页保持原位，靠 scrim 压暗），动效参数直接取主题的 `MotionScheme.expressive().defaultSpatialSpec()`，把 `dampingRatio/stiffness` 映射成 `NavSettleSpec.Spring`（欠阻尼需 `clampOvershoot = false`，否则 `require` 抛异常，见 LEARNINGS G11）。`rememberThemeRouteTransition()` 现在按 COUI / Material / 其余三路分派。新页 alpha 淡入比 COUI 那套多一次全屏离屏合成，重页面仍由 `awaitNavigationSettled()` 保护。依据：**ColorOS 真机（Find X6 Pro）确认手感符合预期** + 单测 114/114 + `assembleDebug` 成功。
- 2026-12-06：**修复 iOS 三条（P1-3 / P1-4 / P2-3）并首次跑通 iosArm64 编译**——① **P1-3 撤销定位来源**：`StructuredMetadata` 新增 `assetLocationLatitude/Longitude` 与 `assetLocationReadable`，iOS 读取时单独保存 `PHAsset.location`；撤销优先用这份相册快照（`null` = 当初就空，应清空），只有拿不到 `PHAsset` 的旧数据才退回文件 GPS——此前用文件 GPS 快照写回 PhotoKit，撤销会把用户改过的相册位置改回拍照坐标；② **P1-4 分享队列丢图**：`IosSharedImportBridge` 改为**先 emit、后标记已接收**，去重名单上限（`MAX_DEDUPE_FILES`）不再删文件；新增 `pruneDeliveredFiles()` 只在「已交付 + 修改超过 7 天」时清理，未交付副本永不删除；③ **P2-3 授权入口**：`SaveModeBottomSheet` 增加 `onRequestAlbumAccess`，需要相册读写权限的平台（`supportsInPlaceExifEdit = false`）在「修改原图」不可用时显示「授权相册读写后重新选图」，由 `ExifEditorController.requestAlbumAccessAndRepick()` 授权成功后重新拉起选择器（只读副本没有 `assetIdentifier`，重读元数据无法变可写）。④ 顺带修掉 `iosMain` 一直存在的四处编译错误（`allKeys` / `localTimeZone` / `timeIntervalSince1970` / `IntVar.value` 缺扩展属性 import），`:composeApp:compileKotlinIosArm64` **首次通过**——Windows 也能做 klib 级验证，详见 LEARNINGS I1。依据：单测 123/123 + `assembleDebug` + `compileKotlinIosArm64` 通过；**iOS 链接与真机行为仍未验证**（需 macOS）。
- 2026-12-06：**修复审查发现的四项 P1/P2（可本机验证部分）**——① **切主题丢会话**：把 `scope` / `backStack` / `ExifEditorController` / viewer 状态 / 选图预取移到 `ExifBoxTheme` 之外。原先它们在其 content 内，而三种引擎是互斥 `when` 分支，从编辑页进设置换引擎会连草稿与撤销历史一起销毁；② **撤销写回越界**：`MetadataPatch.touchedRawTags()` 记录每条批次真正写过的标签（时间组 / GPS 组 / Artist / Software / 显式 override 与 removal；隐私清理返回 `null` 表示按全部可写恢复），`HistoryBatchSummary.restoreTags` 随批次保存，Android `restoreSnapshot` 只回写这些键、删除集合同样收窄——此前按分组过滤仍会把快照里所有可写标签写回去，撤销一批时间修改会覆盖后续批次改的作者/软件；③ **换相册后分页卡死**：`reloadPhotos` 复位 `isLoadingMore`，此前在途续页作废后本页永久不再分页；④ **批量保存漏记**：写循环把非取消异常落成失败结果，收尾刷新被取消时先提交历史与选区、再透传取消。测试：新增 `MetadataPatchTest` 7 例 + controller 撤销标签断言 1 例（共 123/123）。依据：`testAndroidHostTest` + `assembleDebug`；**iOS 三条（P1-3 定位来源、P1-4 分享队列、P2-3 授权入口）本轮未动**，本机无法编译 iosMain。
- 2026-12-06：**修复选图预取泄漏与过期转场注释**——预取引用改成「挂载即移交」：`GalleryPickerScreen` 在 `await()` **之前**调用 `onPrefetchConsumed()`，避免用户在等待期间返回时 `CancellationException` 跳过置空；`ExifEditorApp.prefetchGallery()` 不再用 `!= null` 提前返回，改为 `galleryPrefetch?.cancel()` 后重新 `async`，杜绝下次进相册复用过期快照（新拍照片刷不出来）。另修正 `NavDisplay` 上方注释（Material 已有独立 fade-through，原文只写了 COUI）。依据：单测 115/115 + `assembleDebug` 成功；**「进相册立刻返回 ×2 后新照片可见」需真机确认**。规则见 LEARNINGS H2。
- 2026-12-06：**整理 NumberPicker 分支并补 release 回归清单**——`AppNumberPicker` 由每个引擎两套「传/不传 `textStyle`」调用合并为一次（两个引擎的 `textStyle` 都是非空带默认值的单一重载：COUI 默认 `headlineM`、Miuix 默认 `title1`，故「显式补默认值」与「不传」等价，见 LEARNINGS G18）；`WORKFLOW.md` 新增 §5.9「Release（R8）安装验证」清单（三主题切换、选图→原地/另存、编辑页五个弹窗、滚轮触觉、杀进程恢复，附体积核对命令）。依据：单测 115/115 + `assembleDebug` 成功。
- 2026-12-06：**COUI 数字滚轮点击音：定性为系统设置，非 R8**——release 包实测无声，排查确认是手机「触摸提示音」未开启（`Settings.System.SOUND_EFFECTS_ENABLED = 0`），与 R8 无关：旧 R8 包的播放代码与 ogg 资源都在（dex 含 `COUINumberPickerSound`、包内 `res/hC.ogg`），`SoundPool` 只在系统开关打开时才 `play`。滚轮本身另有库自带触觉反馈（`rememberCouiScaledHaptic`，强度随速度 50–100%、25ms 节流），声音只是附加项。结论：**不把点击音捆到媒体声道**（绕过用户静音意图、会与音乐混播、与 ColorOS 原生行为不一致）；若日后产品要求可选音效，应新增应用内开关并走 `USAGE_ASSISTANCE_SONIFICATION`。保留 `res/raw/keep.xml` 的 `tools:keep` 与 `-keep NumberPickerClickSound` 作为资源收缩保险。产物：`build/ab/exifbox-release-r8-sound.apk`、`build/ab/exifbox-debug-sound-ab.apk`。详见 LEARNINGS G17。
- 2026-12-06：**release 开启 R8 并解释安装体积**——`androidApp` 增加 `release { isMinifyEnabled = true; isShrinkResources = true }` 与 `proguard-rules.pro`（kotlinx.serialization 官方规则、`$$serializer`、`domain.**`、`EditorRoute$*`、`materialkolor.scheme.**` 的 `-dontwarn`）。实测：未混淆 release APK 14.39 MB / dex 38.28 MB → R8 后 **2.44 MB / 4.33 MB**（Debug 20.85 MB）。同时确认「release 装完 75 MB」不是包变大，而是非 debuggable 包被 dex2oat AOT 编译（debug 只 verify），依据见 LEARNINGS G15/G16。产物：`build/ab/exifbox-release-r8.apk`（debug key 临时签名，供真机回归）。**R8 后的运行时行为待真机验证**（序列化路由、弹窗、写回链路）。
- 2026-12-06：**补齐 COUI Monet 表面色并统一 Material 弹窗按钮**——① `buildCouiMonetColors` 改为「按明暗取默认方案 + 一份 `.copy()` 覆盖」，并补 `background`/`surfaceWithCard`/`bar`/`bottomBar`/`cardBackground` 的映射（此前 `CouiCard` 读 `cardBackground` 会保留 COUI 硬编码白/灰，Monet 下与页面有色差）；同时消掉 light/dark 两份逐字相同的参数清单。② `MaterialAppWindowDialog` 的按钮显式传 `ButtonDefaults.shapes()`（M3E 的 `shapes` 无默认值，漏传会静默落回经典重载、失去按压形变），无动作时不再渲染空 `Row`。③ `ExifBoxTheme` 三处重复的 `isDark` 解析抽成 `resolveIsDark()`。新增回归测试 `couiMonetMapsCardAndBarSurfaces`。依据：单测 **115/115** + `assembleDebug` 成功（20.85 MB）；COUI Monet 卡片底色与 Material 弹窗按钮形变**待真机观感确认**。
- 2026-12-06：**整理本轮改动并审查冗余代码**——① 抽出 `ui/picker/GalleryFirstPage.kt`（`GalleryFirstPage` + `loadGalleryFirstPage()`），宿主预取与选图页不再各写一套「权限 → 首屏照片 → 文件夹 → 部分授权」查询（`GalleryPrefetchResult` 与宿主里的 25 行查询块一并删除）；② 选图页两条提交路径合并为本地 `commitFirstPage(page, applyFolders)`；③ `AppWindowDialog` 的 COUI 分支由两个近乎相同的 `CouiWindowDialog` 合并为一个，动作映射抽成局部扩展 `AppDialogAction.toBarAction()`；④ Miuix 按钮行改为 `listOfNotNull(...).forEach`，去掉三份同样的 `AppTextButton`；⑤ 死代码扫描（未使用 import / 私有声明）无命中，`getValue/setValue` 与 `MaterialApp*`、`rememberTheme*` 均为误报（前者是委托隐式使用，后者跨文件调用）。行为不变；依据：单测 114/114 + `assembleDebug` 成功（20.85 MB），真机确认转场、圆角、对话框按钮灰底与预取提速均符合预期。
- 2026-12-06：**转场自动圆角**——`NavDisplay(effects = rememberThemeNavEffects())`：`cornerClipRadius` 取 `rememberNavSystemCornerRadius()`（跟随设备屏幕圆角，读不到或非 Android 为 0 → 不裁剪、零成本），`cornerClipMode` 按几何分：COUI / Miuix 横向滑入用 `Leading`（只圆前缘两角），Material 缩放卡片用 `All`（四角）；裁剪只在转场过程中生效，停稳的整页不裁。依据：**ColorOS 真机（Find X6 Pro）确认圆角生效且与屏幕角一致** + 单测 114/114 + `assembleDebug` 成功。
- 2026-12-06：**修 COUI 对话框次要按钮看不见**——`AppWindowDialog` 的 COUI 分支给 `CouiDialogButtonBar` 显式传 `material = false`：面板仍保留 `materialStroke` 材质描边，但按钮回到 `couiColorContainer8` 常规填充（浅色 8% 黑 / 深色 10% 白）。原因是 `materialStroke = true` 会连带把按钮切成 material 填充（65% 白），而我们没有真正模糊面板，白色叠在实心面板上等于不可见（见 LEARNINGS G10）。主按钮仍是 recommended 主题色实心。依据：**ColorOS 真机（Find X6 Pro）确认次要按钮灰底可见** + 单测 114/114 + `assembleDebug` 成功。
- 2026-12-06：**修复审查确认的 10 项真实缺陷并收敛两端冗余实现**——缺陷侧：① 克隆批次补 `restoreTags`（此前克隆撤销按快照全量回写，会覆盖后续批次改过的作者/软件）；② 克隆「存为新图」也申请写权限（Android 8/9 另存需 `WRITE_EXTERNAL_STORAGE`，此前测试反而固化了不申请的行为）；③ 克隆与保存共用 `writeAssets`：取消与未预期异常都落成结果，已写入照片必进历史；④ `restoreBatch` 逐张捕获异常，取消中断不再误标「已撤销」；⑤ DOCUMENTS / SYSTEM 选择器挂起窗口先行置位 `isProcessing`（`dispatchPicker` 统一 5 分支），返回为空只复位守卫；⑥ iCloud 下载进度回调切回 controller scope（iOS 回调在 PhotoKit 自有队列）；⑦ `requestAlbumAccessAndRepick` 收尾 drain 分享队列、宿主异常按「失败原因」提示而非「用户拒绝」；⑧ 保存历史快照跟随 SAF 重命名的新 URI（撤销不再打到失效地址），scopes/tags 映射同步换键；⑨ 三处收尾重读失败统一经 `refreshBundle` 计入警告（新增 `refreshFailedWarning` 等 3 条文案），Android 侧 MediaStore 时间戳同步失败与 UTF-8 反射降级（中文写 `?`）也改为可解释警告；⑩ iOS `rewriteMetadataLosslessly` 失败路径释放 `CFErrorRef`。冗余侧：新增 `SaveErrorCodes`（17 处字面量归一）、`CameraParamFormat`（两端焦距/EV/闪光/白平衡格式化）、`LatLonFormat`、`ExifDateTimeUtils.pickCaptureTime`（三份时间回退链）；`MetadataPatch.touchesLocation` 收敛 4 处谓词；控制器 `editPendingPatch` 收敛 13 处 `applyEdit` 样板、toast `when` 合并为 `toastOutcome`；两端 File/Asset 六段样板抽 `fileAssetTag`；删除 Android `isRawFormat`/`isHeicFormat`/`isSaveAsNewSupportedFormat` 与 iOS 转发（保留仍在用的 `isInPlaceWritableFormat`）；`ExifEditorApp` 四处 `onOpenGallery` lambda 合一。`CoordTransform` 补粗粒度中国轮廓 + 海南/台湾矩形，首尔/新加坡/德里等邻国不再误判为域内（铁律 4）。依据：单测 **131/131** + `assembleDebug` 成功 + `compileKotlinIosArm64` klib 编译通过（iOS 改动的语法/API 层已验证）；涉及 iOS 运行时行为的条目（CFError 释放、进度回调线程、PhotoKit 路径）仍待 macOS 真机回归。
- 2026-12-06：**清理审查确认的死代码**——删除只写不读的 `WorkbenchUiState.lastSaveResults`（连带 `skippedResults` 组装与 `SaveErrorCodes.SKIPPED`，跳过张数仍由保存状态消息承载）、仅测试引用的 `WorkbenchUiState.privacyCleanLabel()` 与 `BatchTimePlanResult.appliedCount`（相应测试断言一并移除）、恒等包装 `MetadataPatch.effectivePrivacyOptions()`（内部谓词直接读 `privacyOptions`）、零引用的 `PhotoAssetRef.isCloudAsset`（全仓库无引用，也无序列化落盘用途）与 i18n 死文案 `unknownError` 及 5 个 `privacyLabel*`（唯一调用方就是被删的 `privacyCleanLabel`，共减 17 个 i18n 成员接口面）。`CoordTransform` 维持文档声明的 M3 预留状态（本轮已补齐域内判断与单测），不删。依据：单测 **131/131** + `assembleDebug` + `compileKotlinIosArm64` 全部通过。
- 2026-12-06：**收尾第二轮审查遗留**——① 分享队列放行时机纠正：授权成功后不再在 `requestAlbumAccessAndRepick` 里 drain（重选会同步置位 `isProcessing`，紧跟的 drain 必然空转），改为「选图取消 / 选择器异常 / 授权失败」三条路径统一在 `dispatchPicker` 放行；并补测「重选取消」与「拒权」两条真实路径（此前测试用 `onGranted = {}` 恰好绕开生产分支）。② 选择器宿主异常改用独立文案 `photoPickerFailedToast`，不再误报「读取照片失败（1 张）」。③ `restoreSnapshot` 的 `restoreScopes` / `touchedRawTags` 去掉默认值：省略即全量恢复是最危险的缺省，调用方必须显式传（只有隐私清理这类无法逐条列举的补丁才允许显式传 `null`）。④ 新增 `ImageFormatCatalogTest`(5)（铁律 3 的唯一事实源此前只有 Android parity test 间接覆盖）与 `FormatHelpersTest`(3)（`LatLonFormat` / `CameraParamFormat` / `pickCaptureTime`），并补「撤销拒权」与「逐张异常继续执行」用例。依据：单测 **142/142**（20 类）+ `assembleDebug` 成功（22.2 MB）+ `compileKotlinIosArm64` 通过；①②的 iOS 运行时行为仍待 macOS 真机回归。
- 2026-12-06：**合并克隆/保存的收尾逻辑**——新增 `ui/workbench/HistoryBatchFactory`：撤销批次（快照跟随 SAF 重命名、`restoreScopes`/`restoreTags` 按新 key 收窄）只在这里组装，克隆与保存两条路径各写一遍的 30 行分叉删除；新增 `app/BatchWrite.kt`：`runWriteBatch`（逐张写入、取消与未预期异常都落成结果，保存/克隆共用）与 `refreshBundles`（收尾重读，失败计数/取消记账，保存、克隆、撤销三处共用）；`PhotoAssetRef.withRenamedUri()` 收敛「重命名后 id 与 uri 一起换」的三处手写映射。`ExifTagCatalogTest` 去掉硬编码标签条数，改为「非空、无重复、无空名」+ 边缘标签点名（原来加一个标签就误报）；控制器测试统一走 `newController(repository, initialPickerMode, initialSaveModePreference, onShowToast)`，13 处手写 `CoroutineScope + Unconfined + ExifEditorController(...)` 收敛，两个「加载取消」用例合并为一个（同时断言不继续读取、不触发导航、守卫复位）。新增 `BatchWriteTest`(4)/`HistoryBatchFactoryTest`(2)/`PhotoAssetRefTest`(2)。控制器 1246 → 1177 行；未做的是拆 `SaveCoordinator`/`CloneCoordinator`（本轮只合并不搬家）。依据：单测 **149/149**（23 类）+ `assembleDebug` 成功 + `compileKotlinIosArm64`/`compileTestKotlinIosArm64` 通过。
- 2026-12-06：**修复第三轮审查确认的撤销/导入缺陷（含两处次生回归）**——① 撤销回写范围：`MetadataPatch.touchedRawTags()` 只有 `ALL_METADATA` 返回 null，单项隐私清理按 `ExifTagCatalog` 分组展开；Android 新增 `RestoreTagSelector`（有精确 touched 集合时只按它过滤，仅全量清理才按 `restoreScopes` 分组），同时修掉「只清理定位后撤销覆盖后续批次作者/时间」和「raw tag 改/删时间、GPS 标签后撤销不恢复」两处问题。② iOS 分享导入去重名单不再按 100 条截断，`pruneDeliveredFiles` 在文件删除/失效时同步剔除条目，避免 7 天内超过 100 张后老副本被重新投递。③ iCloud 下载进度改用加载令牌（开始复位、结束/取消即失效），晚到回调不会把进度写回。④ SAF 重命名后同步迁移历史列表里的旧批次 URI，且**仅原地写**才迁移（另存为新图返回的 newAssetId 指向副本，迁移会把撤销目标改到副本上）。新增 `RestoreTagSelectorTest`(4) 与「另存不迁移历史」用例。依据：单测 **158/158**（24 类）+ `assembleDebug` + `compileKotlinIosArm64`/`compileTestKotlinIosArm64` 通过；iOS 运行时行为仍待 macOS 真机回归。
- 2026-12-06：**修复第四轮审查确认的问题**——① R8：`proguard-rules.pro` 保留 `ExifInterface$ExifAttribute` 与 `mAttributes`/`mXmpFromSeparateMarker`，release 构建后 `seeds.txt` 已确认类名与两个字段不再改名（此前映射为 zl0/f/t，中文会写成 `?`）。② iOS 分享桥：`setObject` 改为显式 `NSMutableArray`（Kotlin `List` 不能直接作为 property-list 落盘）；事件从 `StateFlow` 改为 `Channel`，冷启动「补收 A + 直达 B」不会被合并丢失；消费端按 `eventId` 去重，切主题重建内容子树时不再重放并重置编辑会话。③ 批量时间：取消分支冻结未写完照片的原序号（`batchTimeRetryTargets`），重试不再与已写入照片撞时间；取消时 skipped 照片保留在选区。④ `touchedRawTags` 时间面收窄为真正写过的 `DateTimeOriginal`（`syncAllTimeFields` 时再加两项），克隆撤销不再覆盖后续改过的另两个时间字段。⑤ `INSPECTED_TAGS` 补 6 个 GPS 标签；`ImageUniqueID` 纳入 `DEVICE_TAG_NAMES`、克隆排除清单与 iOS 设备清理路径。⑥ Android 授权探测（逐 URI `openFileDescriptor`/SAF query）移到 `Dispatchers.IO`，授权框仍在主线程拉起。⑦ 克隆取消清掉「正在克隆…」文案。新增用例：计划取消重试、克隆取消、分享事件去重、另存拒权、撤销取消、时间标签收窄、ImageUniqueID 克隆排除。依据：单测 **164/164**（24 类）+ `assembleDebug` + `assembleRelease`（R8 mapping 复核）+ `compileKotlinIosArm64`/`compileTestKotlinIosArm64` 通过；iOS 运行时行为仍待 macOS 真机回归（NSUserDefaults 桥接、Channel 事件、冷启动双事件）。
- 2026-12-07：**修复核心链路审查的 11 项问题（6 项优先修复 + 5 项已确认问题）**——① **iOS 分享 URL 路径穿越校验**：新增 `SharedImportPathGuard`（单段 basename 校验 + `standardizedURL` 目录包含检查），`IosSharedImportBridge` 在解析、投递、记录去重名单与 7 天清理删除前统一校验，杜绝越界读写删。② **部分失败后追加照片保留冻结时间**：`loadAssets` 追加时保留 `batchTimeRetryTargets` 并仅清空 `batchTimePlan`，`SavePlanner` 在无 `batchTimePlan` 时仍应用 `retryTargets` 并在再次部分失败时仅保留仍失败项的冻结时间，`WorkbenchUiState` 同步纳入 `batchTimeRetryTargets` 展示与校验。③ **旧历史批次撤销冲突拦截**：`HistoryBatchFactory.blockingNewerBatch` 按资产 + 标签/分组交集检测较新未撤销冲突批次，`HistoryScreen` 禁用冲突项撤销并展示提示，`ExifEditorController.restoreBatch` 入口同步拦截并提示。④ **克隆新增时间 Tag 撤销残留**：新增 `RestoreTagSelector.selectRemovals`，有精确 `touchedRawTags` 时不再叠 `RestoreScope` 分组过滤，修复目标缺少 `DateTimeDigitized`/`DateTime` 时克隆后撤销残留的问题。⑤ **设置坐标撤销范围收窄**：`ExifTagCatalog` 新增 `GPS_COORDINATE_TAG_NAMES`（仅经纬度与 Ref 4 项），`MetadataPatch.touchedRawTags()` 仅在清定位时展开全量 `GPS_TAG_NAMES`；`AndroidExifRepository.restoreSnapshot` 仅在全量清除 GPS 时才启用 `clearLocation`，避免撤销坐标改动时误删后续修改的海拔/方向等字段。⑥ **不可往返/只读 Tag 撤销状态明确告知**：`AndroidExifRepository.readMetadata` 采集实际存在的 `nonRestorableTags`（`MakerNote` / `UserComment` / `GPSVersionID` / `GPSProcessingMethod` / `GPSAreaInformation` / `OffsetTime*`），撤销触及时返回 `partialRestore = true` 与可解释警告，`HistoryBatchSummary` 标为「部分撤销」并 Toast 提示；复查确认 iOS 不存在这条分支的真实场景（拿得到 `PHAsset` 时 `location` 一定可读，撤销按相册快照回写即完整复原），于是把此前因 `locationReadable` 恒为 true 而永不可达的 iOS `partialRestore` 分支删掉，⑥ 的能力明确为 Android 独有。⑦ **Android 撤销精确恢复系统时间戳**：`restoreSnapshot` 按快照 `assetCreationEpochMs`/`fileModifiedEpochMs` 直接恢复 MediaStore `DATE_TAKEN` / `DATE_MODIFIED` 与文件 `lastModified`，不再依赖恢复后 EXIF 重算。⑧ **只读 SAF 文档判定**：`AndroidExifRepository.canAttemptInPlaceWrite` 改用 `safDocumentSupportsWrite` 检查 `FLAG_SUPPORTS_WRITE`（同步修复 `MainActivity` 与 `readMetadata`）。⑨ **iOS 原地修改时间/定位主界面同步**：`IosExifRepository.readMetadata` 对 PhotoKit 资产优先采用 `PHAsset.location`（含清空），并把「文件无 `DateTimeOriginal` 或与相册日期不一致」的展示值算进 `StructuredMetadata.displayDateTimeOriginal`（`dateTimeOriginal` 仍保留文件原值，写入/撤销只认它），`WorkbenchUiState.displayDateTime` 优先展示派生值、缺失回退文件值；同时删除控制器保存后临时补的 `displayDateTimeOverride`（那是重启即失效的会话级补丁）。⑩ **iOS Live Photo 另存提示**：`IosExifRepository` `SAVE_AS_NEW` 返回 `warningMessage`，并在 `SaveModeBottomSheet` 保存前提示仅导出静态帧不含配对视频。⑪ **相册分页游标与重复页处理**：`GalleryPaging` 独立推进原始行偏移 `nextOffset` 并容许连续重复页阈值（`MAX_CONSECUTIVE_DUPLICATE_PAGES = 2`），`GalleryPickerScreen` 自动推进窗口偏移，`AndroidMediaStoreGallerySource` 探测到 `QUERY_ARG_OFFSET` 失效返回首页时自动回退游标切片翻页。复查后另修三处：① 删除 iOS 永不可达的 `partialRestore` 分支（相册定位总能读到，撤销本就完整），不再保留两端能力假象；② 展示时间派生下沉到读路径（见⑨）；③ 撤销路径的 `SecurityException` 恢复本地化文案（不再透传系统英文原文），并补 `WorkbenchStateTest` 两条（冻结时间展示与保存可用性、展示值优先级）。依据：单测 **177/177**（25 类）+ `:androidApp:assembleDebug` + `:composeApp:compileKotlinIosArm64` 通过；iOS 链接、Safari/Share URL 越界与两端真机写回/分页/SAF 仍待真机验证。
- 2026-12-07：**修复「分享导入后切主题被拉回照片编辑页」**——根因两条：① 分享事件消费（LaunchedEffect(sharedImportEvent.eventId)）写在 ExifBoxTheme 的 content 里，切引擎/明暗会重建整棵内容子树并让它重跑，而 Android 的事件源是常驻 mutableState，消费后不清空；② Activity 重建时 onCreate 会用同一个启动 Intent 再导入一次。修法：① 导航动作与分享事件消费移到主题分派之外；② 消费完成回调 onSharedImportConsumed 清空 Android 事件源（iOS 的 Channel 天然一次性），`eventId` 去重保留为兜底；③ 启动 Intent 打 share_intent_consumed 标记，配置变更重建不再重复导入（进程被杀后系统重建的 Intent 不带标记，冷启动恢复导入不受影响）；④ 恢复出来的导航栈若没有选区，编辑类路由直接退回首页，避免空白编辑页。测试：新增「退出编辑后重放同一分享事件不再打开编辑页」（178/178，25 类）。依据：`testAndroidHostTest` + `assembleDebug` + compileKotlinIosArm64；iOS 与真机行为待回归。

- 2026-12-08：**完成 M2 撤销历史持久化与双端批量后台保活**——① **撤销历史持久化**：新增 `domain/HistoryStore.kt`（`HistoryStore`、`HistoryCodec`、`HistoryRetentionPolicy` 100 批次 / 30 天裁剪）、`currentEpochMillis()`（Android/iOS actual），`HistoryBatchSummary`/`RestoreScope` 支持 `@Serializable` 并补 `createdAtEpochMs`、真实时间标签 `yyyy-MM-dd HH:mm` 与防重启碰撞的 `batchId`，`proguard-rules.pro` 显式 `-keep HistoryBatchSummary`；Android 走私有目录临时文件原子重命名（`AndroidHistoryStore`），iOS 走 Application Support 原子写入（`IosHistoryStore`）；控制器冷启动异步加载并自动裁剪，落盘在 `NonCancellable` 中串行执行并先等待冷启动加载完成，确保取消/退后台不丢盘且不覆盖旧历史；历史页右上角新增清除按钮与「确认清除历史吗？」二次确认弹窗（`ExifEditorController.clearHistory` 清空内存与磁盘并取消未完成的冷启动加载）。② **双端批量后台保活**：新增 `domain/BackgroundTaskGuard.kt`，`runWriteBatch` 改为返回 `BatchWriteOutcome(attempts, cancelled, pausedForBackground)` 并支持进度回调与安全暂停；Android 新增 `BatchProcessingService`（`dataSync` 前台服务，> 20 张触发、250ms 通知节流、进程内更新/停止规避后台 `startService` 限制、`onStartCommand` 始终先履行 `startForeground` 防止快速任务触发 5 秒超时崩溃、API 35+ `onTimeout` 主动停步）；iOS 新增 `IosBackgroundTaskGuard`（`beginBackgroundTaskWithName` + `NSLock` 防双次释放，过期前安全暂停并保留已完成历史与冻结剩余选区）。依据：新增 `HistoryStoreTest`(3)、`BatchWriteTest`(1)、`ExifEditorControllerTest`(6，含历史页清除按钮落盘)，`:composeApp:testAndroidHostTest` **188/188**（26 类，0 告警）+ `:androidApp:assembleDebug` 通过；iOS klib 编译受容器离线限制未跑，双端保活与持久化重启恢复待真机回归。
- 2026-12-08：**修复分享导入永久丢图与 Android 分项清理漏 XMP**——① iOS 分享桥改为「消费后 ACK」：文件入 Channel 只登记内存 in-flight（同一时刻只允许一批在飞，避免 collectAsState 把连续事件合并），真正加载结束（成功或全部读取失败）才由 ExifEditorApp 的 onSharedImportHandled 回调 IosSharedImportBridge.acknowledgeHandled 写持久化名单并投递下一批；进程在加载前退出时文件不会被标记，下次启动仍可补收；loadAssets 增加 onSettled 结算回调（取消不结算）。② 分项隐私清理不再只删 EXIF/TIFF：新增 XmpCleaner/XmpCleanCatalog（属性式、元素式与 df:Seq 容器写法都能按名删除，大小写不敏感），AndroidExifRepository.cleanXmpForScopes 在同一次写入里清掉 XMP 的 GPS/时间/设备副本；删不干净或写回失败时返回 xmpCleanupResidualWarning/xmpCleanupFailedWarning，不再报告完整清理成功。测试：新增 XmpCleanerTest(4) 与分享结算用例(2)。依据：单测 194/194（27 类）+ compileKotlinIosArm64；iOS 分享 ACK 与 XMP 清理的运行时行为待真机回归。
- 2026-12-08：**修复撤销历史读写可靠性并排除备份**——① HistoryStore.load() 改为返回 HistoryLoadResult（Loaded/Corrupted/Missing），HistoryCodec.decode 对坏 JSON 返回 null；读失败不再被当成空历史整份覆盖，Android/iOS 都先把坏文件改名成 *.corrupt-<时间戳> 隔离再开新记录，隔离失败则本会话禁止落盘并在历史页提示。② 落盘异常不再静默：persistHistoryNow 失败写 historyNotice 提示「重启后可能看不到本次修改的撤销记录」，成功后自动清掉该提示。③ 保活会话改为历史落盘后才释放（ctiveBackgroundSession + eleaseBackgroundSession()，三条写入路径与三个外层 catch 都覆盖），iOS 后台到期时不会先结束任务再丢记录。④ 备份排除：Android 新增 ackup_rules.xml/data_extraction_rules.xml 排除 iles/history/，iOS 给历史目录与文件设置 NSURLIsExcludedFromBackupKey，避免含 GPS/序列号/作者的快照随 Auto Backup 与 iCloud 上云。测试：新增坏历史隔离、不可隔离不覆盖、落盘失败提示三例。依据：单测 197/197（27 类）+ ssembleDebug + compileKotlinIosArm64；真机备份与 iCloud 排除待验证。
- 2026-12-08：**修复写入取消丢结果、克隆重试集合与撤销反馈**——① 单张写入放进 NonCancellable：平台写入一旦提交（saveAttributes/performChanges），取消不再让 pply 抛掉结果；取消只在两张之间生效（nsureActive 检查 + 最后一张写完后再查一次），已提交的照片一定进历史、另存不会多出重复副本。② efreshBundles 遇到取消立即停止继续重读（此前会遍历其余照片、测试还固化了该行为）。③ 克隆取消/后台暂停只移除**成功**目标：失败与未处理的留在 cloneTargetAssets，重试才有意义（此前暂停把失败项一起移出、取消一个都不移）。④ 撤销结果统一可见：成功/部分失败/拒权/异常都写 historyNotice（历史页可见）并弹 toast，不再只写编辑页状态栏。测试：BatchWrite 取消语义重写为「提交后取消仍记账 / 未开始即停」两例，新增克隆暂停保留失败项、撤销失败与拒权提示三例，共 201/201（27 类）。依据：	estAndroidHostTest + ssembleDebug + compileKotlinIosArm64；iOS 真机取消时序待回归。
- 2026-12-08：**修复 Android 分享转换的异常/竞态与 iOS 数值 Tag 静默写入失败**——① Android：新增 `uriToAssetRefSafely`，分享与两个选择器入口逐 URI `runCatching`，单个 Provider 异常只丢这一张；分享事件按 `deliveredShareEventId` 丢弃乱序到达的旧事件（并发 `onCreate`/`onNewIntent` 时后完成者不能再覆盖新事件）；一张都转不成时提示「分享的照片读取失败」。② iOS：`rawTagOverrides` 不再一律按 `CFString` 写——`setMetadataValue` 先按字符串写，ImageIO 拒绝时按 `CFNumber` 重试（ISO/FNumber/经纬度这类属性要求数值），仍失败则收集 Tag 名并随 `SaveResult.warningMessage` 返回 `rawTagWriteIgnoredWarning`，不再报「保存成功」。依据：`assembleDebug` + `compileKotlinIosArm64` + 单测 201/201（27 类）；iOS 数值 Tag 往返与 Android 分享异常路径待真机验证。
- 2026-12-08：**修复 iOS 后台任务结束时机与 SAF 授权持久化**——① `IosBackgroundTaskGuard` 的 expiration handler 改为同步调用 `endBackgroundTask`（此前 `dispatch_async` 到主队列下一轮，handler 返回时任务还没结束，系统可能先挂起进程）；普通 `finish()` 仍走主队列，避免跨线程调用。② 系统文件选择器改为申请 `FLAG_GRANT_PERSISTABLE_URI_PERMISSION` 并在回调里 `takePersistableUriPermission`（先读写、失败退只读），拿不到时提示「未能保存文件访问授权，重启后这批文档的撤销可能失效」，不再等到撤销时才报权限错误。依据：`assembleDebug` + `compileKotlinIosArm64` + 单测 201/201；重启后 SAF 撤销与 iOS 后台过期时机待真机验证。
- 2026-12-08：**收尾低优先级审查项**——① `gradle-wrapper.properties` 增加 `distributionSha256Sum`（取 Gradle 官方 `gradle-9.9.3-bin.zip.sha256`），wrapper 下载分发包时做哈希校验。② 文档漂移修正：`WORKFLOW.md` 不再写「历史只在内存」；`PROGRESS.md` 的相册分页描述改为「API 30+ 服务端分页 + 不支持时回退游标切片」，并补记**已知边界**——OFFSET 按行位置跳过，翻页期间删除前面的照片会跳过一张（`distinctBy` 补不回），彻底解决需 `DATE_TAKEN + _ID` 键集分页。依据：`gradlew --version` 正常解析新属性；该项为文档/构建配置变更，无运行时行为改动。
- 2026-12-08：**自查本轮修复引入的问题并修正**——① iOS 分享 ACK 之后原本会顺手 `scope.pruneDeliveredFiles()`：刚确认的文件若已超过 7 天 TTL 会被立刻删除，而编辑器还要读它另存/回读；改为 ACK 只补投下一批（不清理），并用进程内 `acknowledgedFileNames` 让 TTL 清理放过本进程正在用的副本。② Android 分享消费回调原本无条件清空事件槽：加载期间若又来了新分享，会把新事件一起吞掉；改为仅当状态槽里的那一批与刚处理完的是同一实例时才清空。③ `IosHistoryStore.saveBatches` 重写时删掉了目录创建、且忽略 `writeToFile` 的返回值（写失败被当成成功）；已补回 `createDirectoryAtPath` 并在写入失败时抛出，让控制器提示「历史未落盘」。④ 交叉验证 `distributionSha256Sum`：下载官方 `gradle-9.9.3-bin.zip` 实测 SHA-256 与写入值一致（4f21…e4b）。依据：`testAndroidHostTest` 201/201 + `assembleDebug` + `compileKotlinIosArm64`。
- 2026-12-08：**再审查修复引入的问题**——① iOS 分享 ACK 之后原本会顺手 `pruneDeliveredFiles()`，刚确认的副本若已超 7 天 TTL 会被立刻删除，而编辑器还要读它另存/回读；改为 ACK 只补投下一批，并用进程内 `acknowledgedFileNames` 让 TTL 清理放过正在用的副本。② Android 分享消费回调原本无条件清空事件槽，加载期间到达的新分享会被一起吞掉；改为仅当状态槽里正是刚处理完的那一批（列表实例相同）时才清空。③ `IosHistoryStore.saveBatches` 重写时漏掉目录创建、且忽略 `writeToFile` 返回值（写失败被当成成功）；补回 `createDirectoryAtPath` 并在失败时抛出。④ **撤销保真**：分项隐私清理现在会删 XMP 副本，但 `touchedRawTags` 没有记录 `XMP`，撤销不会回写整块 XMP，原值永久丢失；已在 `MetadataPatch.touchedRawTags()` 补上 `XMP`（分项清理时），撤销按快照恢复整块 XMP。⑤ 交叉验证 `distributionSha256Sum`：下载官方 `gradle-9.9.3-bin.zip` 实测 SHA-256 与写入值一致。依据：`testAndroidHostTest` 201/201 + `assembleDebug` + `compileKotlinIosArm64`。
