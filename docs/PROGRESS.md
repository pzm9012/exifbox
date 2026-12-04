# PROGRESS.md — 当前进度与下一步

> 状态依据 2026-12-04 的源码检查与本地构建验证：**单测 21/21 通过、Debug APK 构建成功**（JDK 21 + Android SDK 37.2）；真机写回尚未验证。更新本文件时请写清依据：代码 / 单测 / 模拟器 / 真机。

## 1. 验证状态

| 项 | 状态 | 说明 |
| --- | --- | --- |
| `:composeApp:testAndroidHostTest` | 通过 | 5 个测试类、28 个用例全部通过（2026-12-04，JDK 21） |
| `:androidApp:assembleDebug` | 通过 | `androidApp/build/outputs/apk/debug/androidApp-debug.apk`，约 13.3 MB |
| iOS 编译 | 无法在本机验证 | 需 macOS + Xcode，见 WORKFLOW |
| 真机写回/权限/格式 | 未验证 | 依赖下方清单逐项执行 |

## 2. 里程碑总览

| 里程碑 | 状态 | 依据 |
| --- | --- | --- |
| M1 工程骨架与单图闭环 | 代码完成，构建与单测通过，待真机验收 | 工程、双端选图、工作台、编辑、隐私清理、双保存路径均已实现；Debug APK 可构建 |
| M2 批量、隐私清理与撤销修改 | 大部分完成 | 批量时间四种模式、逐张写回、保存方式前置校验已完成；撤销快照持久化仍缺 |
| M3 平台边界加固 | 未开始 | 仅 `CoordTransform` 工具就绪，未被调用；无地图、无保活 |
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
  - 批量时间不再强行打开 `syncAllTimeFields`，尊重工作台的「同步全部时间字段与时区」开关。
  - 时间未匹配的照片不会整张丢弃：定位、隐私清理、原始 Tag 等其他修改照常写入；完全没有变更的照片才跳过。
  - 切换时间规则时清空旧时区偏移，避免 OFFSET 沿用上一次「统一设置」的 `OffsetTime`。
  - 部分失败时只保留失败项在选区、同时保留时间规则与其他待保存修改，重试不会重复写已成功的照片；跳过项写入 `lastSaveResults`（`errorCode = SKIPPED`）。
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
  - 双写回路径：仅时间/定位走 `PHAssetChangeRequest`；其他改动走 `CGImageDestinationCopyImageSource` + `PHAssetCreationRequest`；全清时显式保留 `tiff:Orientation`。
  - iCloud：`networkAccessAllowed=true` + 进度回调 + 取消请求；读取失败给出网络提示。
  - Share Extension（纯 Swift）→ App Group `SharedImports` → `exifbox://import` → `IosSharedImportBridge`；导入项 `canModifyOriginal=false`。
- **UI**：单页工作台（顶部信息条 + 时间/位置/参数三卡 + 底部操作栏）、Miuix `TopAppBar` 大标题（展开左上、滚动收起为居中标题）、`NumberPicker` 时间与时区、坐标编辑弹窗、原始 Tag 列表（分组折叠、搜索、仅看已改、diff 高亮、单条编辑/删除/还原）、批量时间 sheet（四种模式 + 负向偏移滚轮 + 递增步长）、隐私清理 sheet、保存方式 sheet、历史页（批次撤销）、Android 分享意图与 iOS 分享事件接入。
- **测试**：`CoordTransformTest`(2) / `ExifDateTimeUtilsTest`(5) / `FilenameTimeParserTest`(3) / `WorkbenchStateTest`(6) / `BatchTimePlannerTest`(12)，共 28 例。

## 4. 部分完成与缺口（重要）

按影响排序，修完请把对应条目移到上面的「已完成」并注明验证方式。

1. **撤销修改只在内存**：`WorkbenchUiState.historyBatches` 与快照都随进程销毁；无 Room/SQLDelight；重启后无法撤销；批次 id 为自增占位、时间戳写死「刚刚」；无 100 批次/30 天清理策略。
2. **Android HEIC 仍不可写**：现在会在保存前返回 `ANDROID_HEIC_WRITE_UNSUPPORTED`（不再走必然失败的路径），但功能本身缺失，需要 Exiv2/Rust 才能读写 HEIC 容器；当前只能查看，或改用 iOS 端另存。
3. **批量文件名提取没有逐张预览页**：应用规则时只提示「N 张将跳过」，保存结果里再汇总；尚缺类似相机导入的确认列表（逐张显示解析出的时间、可勾选跳过）。
4. **位置无地图**：只有经纬度文本输入与展示；`CoordTransform` 无调用方；迷你地图与全屏拖选未做，GCJ-02 展示/回写未接。
5. **后台保活缺失**：无 `BatchForegroundService`；iOS 无 `beginBackgroundTask`；大批量切后台会被系统挂起，失败汇总与一键重试也还没做。
6. **iCloud 进度未上屏**：仓库层有 `onCloudDownloadProgress`，`WorkbenchUiState.cloudDownloadProgress` 有字段，但 UI 没有进度条与取消入口。
7. **工程化缺口**：无 release 签名/混淆/CI；无 iOS 自动化构建；`.gitignore` 已覆盖常见产物。

## 5. 已知风险

- **Miuix 处于 rc**：`WindowBottomSheet`、`NavDisplay`、`NumberPicker` 的 API 与行为可能在升级时变化，升级需逐屏回归。
- **单测覆盖不到写回**：权限、MediaStore、PhotoKit 全部靠真机；模拟器结果不可信。
- **Motion Photo**：目前只做拦截，未验证「字节拷贝另存」是否完整保留尾部视频流，需要样本真机测试。
- **批量时间只按墙钟偏移**：相对偏移不处理时区切换（只移动本地时间字符串）；跨时区旅行照片需要用户自行补偿时区字段。
- **iOS 能力落差**：非时间/定位编辑已在保存方式里前置禁用「修改原图」，但写入历史仍只能撤销时间与定位（PhotoKit 能力所限）。
- **撤销语义**：iOS 撤销无法回滚 EXIF Tag 层面；文案与实现要对齐。

## 6. 下一步建议（按优先级）

1. **持久化撤销修改（M2 收尾）**
   - 引入 Room KMP 或 SQLDelight，建 `edit_batches` / `edit_snapshots`（结构见 PROJECT §5）。
   - 写原图前落库快照；历史页从库读；支持单张与整批撤销、Before/After 对比、`asset_missing` 状态。
   - 验收：杀进程重启后历史仍在；撤销后时间/定位/排序恢复；原图删除后提示失效。
2. **批量时间真机验证与预览页**
   - 按 WORKFLOW §5.7 验证四种模式；补文件名提取的逐张确认列表与失败明细导出。
   - 验收：20 张微信导出照片按序号递增后相册排序正确；单张失败不影响其余。
3. **地图与坐标系**
   - 位置卡迷你地图 + 全屏拖选；展示走 GCJ-02，回写逆变换；中国大陆边界判断。
   - 验收：同一坐标在 WGS-84 存储与 GCJ-02 展示间往返误差在可接受范围（现有单测为基准）。
4. **后台保活与逐张容错**
   - Android 前台服务 + 通知进度；iOS `beginBackgroundTask`；批量汇总报告与一键重试。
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
