# PROJECT.md — 产品与架构

本文回答「做什么、长什么样、为什么这样设计」。
具体怎么写代码见 [`CONVENTIONS.md`](./CONVENTIONS.md)，怎么构建验证见 [`WORKFLOW.md`](./WORKFLOW.md)，当前完成度见 [`PROGRESS.md`](./PROGRESS.md)。

## 1. 定位

面向 Android / iOS 的**本地化照片时间与 EXIF 元数据管理工具**。所有文件读写都在设备本地完成，不上传任何照片。

解决三类高频问题：

1. **相册时间线错乱**：相机忘记调时区/夏令时，或跨时区拍摄导致系统相册排序错误。
2. **批量整理**：成百上千张照片需要统一时间、按文件名修复、去重排序。
3. **隐私与专业查改**：分享前清理定位/设备信息，同时不破坏照片方向、色彩与 HDR；专业用户逐个 Tag 查看与修改。

### 非目标（当前不做）

- 不做云端同步、账号体系、服务端处理。
- 不做像素级修图/滤镜（只改元数据，不改像素）。
- 不写 RAW（防损坏厂商 MakerNote），不处理视频（选择器只筛图片）。
- 不做跨设备传输 / NAS 集成。

## 2. 功能规格

### 2.1 四种打开方式

| 入口 | Android | iOS | 写回能力 |
| --- | --- | --- | --- |
| 应用内相册 | 自建自适应列数相册网格（**默认**，`GridCells.Adaptive(104.dp)`，360dp 手机 3 列、平板/横屏自动增列，设置可切换；动态照片左上角显示光环角标（中心圆环 + 18 点外圈）），直接查 `MediaStore` 拿真实可写 URI（Coil 3 加载缩略图） | —（iOS 仅 PHPicker） | 持有真实引用；能力取决于格式（见 4.1） |
| 系统文件选择器 | SAF `OpenMultipleDocuments`（设置可选） | 不支持 | `media.documents` URI 可还原为 MediaStore URI 按需授权原地写，否则仅存为新图 |
| 系统照片选择器 | Android Photo Picker（设置可选） | 系统 `PHPickerViewController`，取 `assetIdentifier` | 只读 URI，**只允许存为新图** |
| 系统照片分享菜单 | `ACTION_SEND` / `ACTION_SEND_MULTIPLE`（`image/*`），`MainActivity` 接收 URI 列表 | 轻量 Swift `Share Extension` 拷入 App Group，`exifbox://import` 拉起主 App | 来源无相册关联时 `canModifyOriginal=false`，**只允许存为新图** |

iOS 分享扩展进程内存上限约 120 MB：**扩展内绝不启动 Compose/Skiko 渲染**，只做文件中转（见 `iosApp/project.yml` 注释与 `ShareViewController.swift`）。

### 2.2 两种查看与编辑模式

平台层读取单张照片时一次性组装「结构化摘要 + 原始扁平字典」，切换视图不重复读盘。

1. **可视化视图（日常整理）**
   - 时间面板：`DateTimeOriginal` / `CreateDate` / `ModifyDate`，以及相册显示时间与文件修改时间；默认「联动同步全部时间字段」。**应用不提供时区编辑**：`OffsetTime*` 只读，换算时区时使用设备当前时区。
   - 位置面板：经纬度 + 逆地理名称（可选）+ 地图选点/清空（地图待实现，见 PROGRESS）。
   - 拍摄与文件摘要：机身/镜头、焦距、光圈、快门、ISO、闪光灯、分辨率、格式、体积、是否实况/动态。
2. **原始数据列表（专业用户）**
   - 按 `EXIF` / `TIFF` / `GPS` / `XMP` / `File/Asset` 分组折叠。
   - 支持关键词搜索、仅看已改、修改项 diff 高亮。
   - 每条 Tag 带 `isWritable`，只读字段置灰，避免无效写入。
   - iOS 删除原始标签时，标签已不存在即视为成功。删除失败且标签仍在时终止保存，避免导出用户要求移除的信息。普通原始标签写入失败时，保存其余修改并提示未写入的标签。

### 2.3 批量处理场景

1. **相对时间偏移**：统一加/减天、时、分、秒（修正相机时间漂移、时区误设造成的整体偏差）。
2. **统一设置时间 + 按序递增**：基准时间 + 每张递增 N 秒（默认 1 秒），保证系统相册排序不变。
3. **文件名自动提取时间**：内置标准相机命名（`IMG_20230501_143022.jpg`）、微信（`mmexport1682922622000.jpg` / `wx_camera_...`）、截屏（`Screenshot_2023-05-01-14-30-22`）与自定义正则；失败项单独标红跳过。
4. **多选差异态编辑**：值相同正常展示，不同显示「多个值」；保存时**只下发用户显式改过的字段 diff**，不覆盖其他照片独立的曝光/镜头/定位。

### 2.4 隐私清理

独立入口，单张与批量均可，多选组合（`PrivacyCleanOption`）：

同一次保存中，清理优先于同类待保存修改，包括批量时间、按拍摄时间重命名、坐标和原始标签。分项清理也会跳过原始 XMP 的整块覆盖，避免其中包含被清理的字段。

| 选项 | 清理内容 | 备注 |
| --- | --- | --- |
| `LOCATION` | `ExifTagCatalog.GPS_TAG_NAMES` 全集（含 `GPSDestBearing/Distance(Ref)`、`GPSDifferential`、`GPSHPositioningError`）+ 相册资产关联定位 | iOS 额外用 `kCGImageMetadataShouldExcludeGPS` 去掉 XMP 侧副本 |
| `TIME` | 拍摄/创建/修改时间与子秒、时区标签 | 提示：系统相册可能回退到导入时间 |
| `DEVICE` | 品牌/机型/镜头/序列号/`Software`/作者/版权/`UserComment`/`ImageUniqueID`（iOS 另含 `xmp:CreatorTool`） | |
| `ALL_METADATA` | 上述三类之和（`ALL_CLEANABLE_TAGS`：GPS + 时间 + 设备 + 曝光/闪光/白平衡/描述/`MakerNote`/XMP） | Motion Photo 禁止原地执行 |

**清理范围的实际边界（不要过度承诺）**：Android 端基于 `androidx.exifinterface`，只能删除它能枚举的 EXIF/TIFF/XMP 标签；**IPTC（JPEG APP13）无法清除**，`ImageUniqueID` 等已补入清单。iOS 端清时间/设备/单条标签时必须整体替换元数据（见 `LEARNINGS.md` B7），清定位则走定向排除。验收一律回读导出文件，不看相册是否显示位置。

**安全红线**：任何清理都必须保留 `Orientation`、`ICC Profile`（色彩空间）、HDR 增益图辅助信息；实现方式是写入前备份、写后恢复（两端均已实现）。

### 2.5 两种保存模式与撤销修改

历史页在批次尚有待撤销照片时显示已完成的张数，例如「已撤销 2/5 张」。重试只处理剩余照片。若已处理的照片中有字段无法完整恢复，额外显示「部分字段未恢复」。

- **修改原图**：Android 走 `MediaStore` 可写 URI + `ExifInterface`；iOS 仅时间/定位走 `PHAssetChangeRequest`，其他字段不支持原地（见 4.1）。保存方式弹窗会按平台能力（`supportsInPlaceExifEdit`）与 patch 类型前置置灰，避免点了才失败。写权限按保存方式申请：Android 8/9 的「存为新图」同样需要 `WRITE_EXTERNAL_STORAGE`。
- **存为新图**：字节拷贝 + 容器级元数据改写，`IS_PENDING` 原子入库（Android）/ `PHAssetCreationRequest` 入库（iOS）；可选「删除原图」二次确认（未实现）。
- **撤销修改**：每次「修改原图」前保存完整原始元数据快照，同时记录本次补丁实际动到的字段分组（`restoreScopes`）、精确标签集（`restoreTags`）与「定位是否可读」（`locationReadable`）；撤销只恢复这些字段——只改时间不会改写相册日期，只改定位不会因为读不到 GPS 就清空原图定位。批量写入按张记录结果，中途取消或后台时间将尽时已完成的照片仍进历史并落盘，未写入的照片留在选区避免重复写。已通过 `HistoryStore` 原子 JSON 持久化（Android 私有目录 / iOS Application Support），保留最近 **100 批次或 30 天**（`HistoryRetentionPolicy`）。
- **动态照片导出为静态照片**：单选动态照片（Android Motion Photo / iOS Live Photo）时，在照片编辑页底部提供独立操作入口（副标题「另存为新图」，点击直接导出；存在未保存的 EXIF 草稿时先 Toast 提示导出基于原图、不含未保存修改，不弹确认框），无损生成静态照片副本（`*_static.jpg` 或原始静态帧），不修改原图也不清空当前未保存的 EXIF 草稿；Android JPEG 直接修补 APP1 XMP 段（Google v1/v2、三星 SEFT），零重编码保留 EXIF 私有标签（如小米徕卡参数）、MakerNote、ICC 与 Ultra HDR Gainmap；HEIC/RAW 返回明确错误码。

## 3. 架构

### 3.1 分层与数据流

```text
┌──────────────────────── commonMain（KMP + Compose）────────────────────────┐
│  UI: Home / PhotoEditor / GalleryPicker / RawTags / History / Settings / About│
│       ↕ 单向状态（WorkbenchUiState + pendingPatch + undo/redo 栈）           │
│  domain: 模型、PlatformExifRepository / PlatformGallerySource 契约、        │
│          usecase（CoordTransform / ExifDateTimeUtils / FilenameTimeParser）│
└───────────────────────────────────┬────────────────────────────────────────┘
                                    │ expect/actual 或直接接口实现
        ┌───────────────────────────┴───────────────────────────┐
        ▼                                                       ▼
┌─ androidMain ────────────────────┐        ┌─ iosMain ─────────────────────────┐
│ AndroidExifRepository            │        │ IosExifRepository                 │
│  MediaStore + ExifInterface      │        │  PhotoKit + ImageIO               │
│ AndroidMediaStoreGallerySource   │        │ IosPhotoPicker / ImportBridge     │
└──────────────────────────────────┘        └───────────────────────────────────┘
        │                                                       │
        ▼                                                       ▼
  系统 MediaStore / 文件系统                            系统相册 / iCloud
```

约定：

- 读 → `PhotoMetadataBundle`（结构化 + 原始 Tag）；改 → `MetadataPatch`（只装 diff）；写 → `SaveResult`。
- UI 不直接调用平台 API，也不做权限判断；能力位由 `PhotoAssetRef.canModifyOriginal` 携带。
- 保存成功才清空 `pendingPatch`，失败保留供重试；原地保存成功后重新读一次元数据刷新界面。

### 3.1.1 主题与组件层（Miuix / Material 3 Expressive / COUI 三引擎）

- 三套 UI 引擎共用同一套页面代码：`Miuix 0.9.5-rc06`（默认）、`Material 3 Expressive`（`org.jetbrains.compose.material3:material3:1.13.0` + `com.materialkolor:material-color-utilities:6.1.0`）与 `COUI 2.3.0`（`coui-ui` + `coui-preference` + `coui-blur`）。版本统一登记在 `libs.versions.toml`。
- `ExifBoxTheme(appearance)` 是唯一主题入口：Material 挂 `MaterialExpressiveTheme` + `MotionScheme.expressive()`，COUI 挂真实 `COUITheme`，两者均把 `colorScheme` / 排版 / `LocalIndication` / `LocalOverscrollFactory` 桥接给 `MiuixTheme`；三套引擎共享统一的 Monet 开关、动态颜色、9 档色彩风格与 2 档色彩规范（2021 / 2025）。
- 所有页面只面向 `ui/theme/AppComponents.kt` 的 `App*` 组件；风格由 `LocalThemeStyle` 决定，不在页面里判断平台或 SDK 版本。
- 材质：Miuix 顶栏使用 miuix-blur 的 `progressiveTextureBlur`（`ProgressiveBlur.Top` 渐进模糊）；COUI 顶栏使用 coui-blur 的 `TopAppBarGlow`（凝光：backdrop 模糊 + 渐变底色）；对话框使用 `materialStroke` 材质描边。**窗口级毛玻璃需要 `OverlayDialog` + `CouiScaffold` 宿主，当前不做**——对话框保持实心面板，这是明确的产品边界。
- `coui-blur` 的 AAR minSdk 是 33，通过 `tools:overrideLibrary` 放行；能力由 `isCouiMaterialSupported()` 守卫（Android 13+ 且 RuntimeShader 可用），低版本/不支持时自动回退纯色顶栏与对话框。
- 导航框架仍由 `miuix-nav` 提供（COUI / Material 都没有 nav 模块），但**转场按主题选择**：`rememberThemeRouteTransition()` 在 COUI 下用 `app/ThemeTransitions.kt` 的 `CouiRouteTransition`（新页整页滑入、不缩放；被覆盖页只做 1/4 宽度视差、不加 alpha；程序化转场 300ms `COUIMoveEaseEasing` tween），Material 下用 `MaterialRouteTransition`（fade-through：新页自下方 12dp 淡入 + 0.92→1 放大，被覆盖页不动；时长/曲线取自主题的 `MotionScheme.expressive().defaultSpatialSpec()`），Miuix 仍用 `NavTransitions.MiuixDefault`；预测性返回与返回手势仍走 miuix-nav。转场圆角由 `NavDisplayEffects` 统一处理：半径跟随设备屏幕圆角（`rememberNavSystemCornerRadius()`），集合按几何选择（滑入用 `Leading`、缩放卡片用 `All`），只在动画过程中裁剪。
- 代价：三套 UI 库使 Debug APK 约为 21 MB；升级任一 UI 库都需双端真机回归。

### 3.2 模块与源码地图

```text
exifbox/
├── androidApp/                       # com.android.application（AGP 9.5）
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml       # READ_MEDIA_IMAGES / READ_EXTERNAL_STORAGE(≤32) /
│       │                             # ACCESS_MEDIA_LOCATION + MAIN/SEND/SEND_MULTIPLE
│       └── kotlin/com/fmyron/exifbox/MainActivity.kt
├── composeApp/                       # com.android.kotlin.multiplatform.library（withHostTest）
│   ├── build.gradle.kts
│   └── src/
│       ├── commonMain/kotlin/com/fmyron/exifbox/
│       │   ├── app/ExifEditorApp.kt            # 主题、路由、保存/撤销编排（含 ExifEditorController / BatchWrite）
│       │   ├── domain/                         # PlatformExifRepository / HistoryStore / BackgroundTaskGuard / SaveErrorCodes
│       │   ├── domain/usecase/                 # CoordTransform / ExifDateTimeUtils / FilenameTimeParser / BatchTimePlanner / SavePlanner / MotionPhotoStripper
│       │   └── ui/                             # components / home / picker / workbench / sheets / rawtags / history / settings / about
│       ├── commonTest/kotlin/com/fmyron/exifbox/     # 共享单测，含 androidHostTest 的统计见 PROGRESS.md
│       ├── androidMain/kotlin/com/fmyron/exifbox/    # platform / picker / ui/components
│       └── iosMain/kotlin/com/fmyron/exifbox/        # MainViewController / platform / picker / share
├── iosApp/
│   ├── project.yml                   # XcodeGen 唯一事实源
│   ├── iosApp/                       # SwiftUI 宿主（App Group + exifbox://）
│   └── ShareExtension/               # 纯 Swift 扩展（不链接 ComposeApp）
├── gradle/libs.versions.toml         # 版本唯一来源
└── docs/                             # 本套文档
```

### 3.3 核心模型与接口

字段定义以 [`PlatformExifRepository.kt`](../composeApp/src/commonMain/kotlin/com/fmyron/exifbox/domain/PlatformExifRepository.kt) 为准，这里只记语义：

| 类型 | 作用 |
| --- | --- |
| `PhotoAssetRef` | 照片引用：`id` / `uriOrPath` / `fileName` / `mimeType` / `canModifyOriginal` / `isLiveOrMotionPhoto` / `bucketName` / `bucketId` |
| `StructuredMetadata` | 结构化摘要（时间、时区、WGS-84 经纬度、相机/镜头/曝光/尺寸/体积/方向） |
| `RawMetadataTag` | 原始 Tag（`group` / `key` / `displayValue` / `rawValue` / `isWritable`） |
| `PhotoMetadataBundle` | 上述两者的组合，界面与撤销快照的基本单位 |
| `MetadataPatch` | 待写入 diff：时间/是否同步全部时间/清定位/新坐标/隐私预设/Tag 覆盖与删除；`isTimeOrLocationOnly()` 供 iOS 走快速路径。**不含时区字段** |
| `SaveResult` | 写回结果：`success` / `newAssetId` / `errorCode` / `errorMessage`（中文、面向用户） / `warningMessage`（写入成功但部分操作被跳过，如重命名失败） |
| `SharedImportEvent` | 分享入口事件（`eventId` + `assets`），Android 用自增计数、iOS 用 StateFlow |

接口语义：

| 方法 | 约定 |
| --- | --- |
| `supportsInPlaceExifEdit` | 平台是否支持原地写「非时间/定位」字段：Android `true`、iOS `false`；供保存方式前置校验 |
| `readMetadata(asset, onCloudDownloadProgress)` | 一次读全量；iOS 仅在需要下载 iCloud 原图时回调进度；读取失败抛异常，由 `ExifEditorApp` 的 `runCatching` 兜底 |
| `requestWritePermission(assets)` | 批量一次授权：Android `MediaStore.createWriteRequest`（API 30+）/ `RecoverableSecurityException`（API 29，写回时再处理）；iOS `PHPhotoLibrary.requestAuthorization` |
| `applyMetadataPatch(asset, patch, mode)` | 单张写回，**不抛业务异常**，失败用 `SaveResult.errorCode` 表达；批量由 UI 逐张调用并汇总 |
| `restoreSnapshot(asset, beforeBundle)` | 用快照 bundle 构造回滚 patch 并写回 |
| `exportStaticPhoto(asset)` | 无损导出动态/实况照片的静态副本（不修改原图；Android JPEG 剥离尾部视频与动态 XMP，iOS 仅导出静态帧） |
| `PlatformGallerySource` | `hasReadPermission` / `requestReadPermission` / `loadGalleryPhotos(limit = 500)` |

### 3.4 两端实现要点

- **Android**：`MediaStore` 查询真实可写 URI → `ExifInterface` 读；原地写用 `openFileDescriptor(uri, "rw")`；另存走「字节拷贝临时文件 → 改元数据 → `IS_PENDING` 入库」；写后同步 `DATE_TAKEN` / `DATE_MODIFIED` / 文件 `lastModified`。
- **iOS**：仅改时间/定位 → `PHAssetChangeRequest`（保留 Live Photo、iCloud 状态）；其他改动 → `CGImageSource` + `CGImageDestinationCopyImageSource` 零重编码改写后 `PHAssetCreationRequest` 入库；`ALL_METADATA` 时显式保留 `tiff:Orientation`。

## 4. 平台边界

### 4.1 格式能力矩阵

| 格式 | 查看 | Android 原地写 | Android 另存 | iOS 原地写（时间/定位） | iOS 另存 |
| --- | --- | --- | --- | --- | --- |
| JPEG / JPG | 完整 | 支持 | 支持 | 支持 | 支持 |
| HEIC / HEIF | 完整 | 不支持（`ExifInterface` 限制） | 不支持（返回 `ANDROID_HEIC_WRITE_UNSUPPORTED`，待 Exiv2/Rust） | 支持 | 支持 |
| PNG / WebP | 支持 | 支持（PNG 依赖 `eXIf` chunk 兼容性） | 支持 | 支持 | 支持 |
| RAW（DNG/ARW/CR2/CR3/NEF/RAF/ORF/RW2） | 只读 | 禁用（防损坏 MakerNote） | 禁用 | 禁用 | 禁用 |
| iOS Live Photo | 完整 | — | — | 完整保留实况 | 仅导出静态帧（需提示） |
| Android Motion Photo | 完整 | 仅分项清理；禁止原地 `ALL_METADATA` | 支持（字节拷贝，尾部视频流完整性待真机确认；JPEG 支持独立无损导出静态图） | — | — |
| 视频（MP4/MOV） | 一期过滤 | — | — | — | — |

> 代码中 `isSaveAsNewSupportedFormat` 目前对 HEIC 放行，但随后 `ExifInterface` 对 HEIC 必然失败，这是已知缺口，处理方式见 PROGRESS。

### 4.2 系统时间戳限制

- **Android（非 Root）**：文件系统 `birthtime`/`ctime`（inode 创建时间）无标准 API 可改。能改的是 **EXIF 时间 + `MediaStore.DATE_TAKEN` + 文件 `lastModified`**。
- **iOS**：应用无法碰相册文件底层时间戳，系统相册依赖 **`PHAsset.creationDate` + 文件内 EXIF**。
- **文案**：统一用「拍摄时间 / 相册显示时间 / 文件修改时间」，不承诺修改系统不可写的创建时间。

### 4.3 iCloud 与弱网

iOS 开启「优化 iPhone 储存空间」后本地只有低清缩略图：

- 仅改时间/定位无需下载原图；
- 读取完整 EXIF 或 ImageIO 写回时必须 `PHImageRequestOptions.isNetworkAccessAllowed = true`，通过 `progressHandler` 上报进度，支持取消与无网报错兜底。

### 4.4 HDR 与色彩空间

旗舰机直出普遍带 Display P3（ICC Profile）与 HDR 增益图（Apple HDR / Android Ultra HDR）。所有修改与另存都不得走解码重压缩，必须基于容器级元数据改写，确保辅助图与色彩配置零丢失。

### 4.5 坐标系

EXIF 规定 `GPSLatitude` / `GPSLongitude` 以 **WGS-84** 存储。若地图使用国内图源（高德/腾讯，GCJ-02）：展示前 `WGS-84 → GCJ-02`，拖拽回写前 `GCJ-02 → WGS-84`，并做中国大陆边界判断，境外直通。实现见 `domain/usecase/CoordTransform.kt`（当前尚无调用方）。

### 4.6 批量容错与后台保活

- 逐张独立处理：单张失败记录原因并继续，结束后保留失败项供重试（并冻结按序递增目标时间）。
- 已通过 `BackgroundTaskGuard` 接入双端保活：Android 大批量（> 20 张）启 `BatchProcessingService`（`dataSync` 前台服务）展示低打扰进度通知（API 35+ 超时主动停步）；iOS 调用 `UIApplication.beginBackgroundTaskWithName`，系统回收后台时间前安全暂停并保留已完成历史与剩余选区（真机回归待验证）。

## 5. 持久化设计

当前已落地基于 `kotlinx.serialization.json` 的原子 JSON 持久化（`domain/HistoryStore.kt`）：

- **存储位置**：Android 为应用私有目录 `files/history/edit_batches.json`（临时文件写入后原子重命名，`AndroidHistoryStore`）；iOS 为 `Application Support/ExifBox/history_batches.json`（`atomically = true`，`IosHistoryStore`）。
- **数据结构**：直接序列化 `List<HistoryBatchSummary>`（含 `batchId`、`title`、`timestampLabel`、`createdAtEpochMs`、`snapshots`、`restoreScopes`、`restoreTags`、`reverted`、`partiallyReverted`、`badgeLabel`）；R8 已在 `proguard-rules.pro` 显式保留 `HistoryBatchSummary`。
- **清理与清空**：`HistoryRetentionPolicy` 自动裁剪超出 **100 批次** 或 **30 天** 的旧记录；历史页右上角提供清除按钮，经「确认清除历史吗？」二次确认后清空内存与磁盘记录。

若后续需要单张维度检索或 Before/After 对比，可演进为以下关系表结构（Room KMP / SQLDelight）：

**`edit_batches`**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `batch_id` | TEXT PK | 批次 ID |
| `created_at` | INTEGER | 时间戳 |
| `operation_type` | TEXT | `single_edit` / `batch_offset` / `privacy_clean` |
| `summary` | TEXT | 展示用摘要 |
| `total_count` | INTEGER | 张数 |
| `reverted` | INTEGER | 是否已撤销 |

**`edit_snapshots`**

| 列 | 类型 | 说明 |
| --- | --- | --- |
| `snapshot_id` | TEXT PK | 快照 ID |
| `batch_id` | TEXT FK | 所属批次 |
| `asset_id` | TEXT | 照片 ID（Android URI / iOS localIdentifier） |
| `uri_or_path` | TEXT | 回滚定位 |
| `file_name` | TEXT | 文件名 |
| `before_metadata_json` | TEXT | 修改前完整元数据 |
| `after_metadata_json` | TEXT | 修改后元数据（用于 Before/After） |
| `status` | TEXT | `applied` / `reverted` / `asset_missing` |

## 6. 里程碑与验收范围

> 这里是**范围定义**，完成情况以 [`PROGRESS.md`](./PROGRESS.md) 为准。

| 里程碑 | 范围 | 验收 |
| --- | --- | --- |
| M1 工程骨架与单图闭环 | KMP + Miuix 工程、双端选图、单页工作台、时间/坐标/原始 Tag 编辑、隐私清理、双保存模式 | 双端 JPEG/HEIC 改时间后系统相册排序同步生效；Android Debug APK 可装 |
| M2 批量、隐私清理与撤销修改 | 多选差异态、批量偏移/按序递增/文件名提取（含预览）、隐私清理四档、快照库 + 历史页 + 撤销 | 真机验证方向与 ICC 保留；撤销后时间/定位/排序完整恢复 |
| M3 平台边界加固 | iCloud 下载进度、格式矩阵与策略分流、地图选点 + 坐标系、逐张容错汇总、后台保活 | 断网/云图/RAW/Motion Photo 场景都有明确提示或降级；100+ 张批量切后台不中断 |
| M4 分享入口与真机回归 | Android `ACTION_SEND(_MULTIPLE)`、iOS Share Extension 全链路、回归矩阵 | 第三方 App 分享拉起后正确降级为「存为新图」；回归矩阵全绿 |

### 真机回归矩阵

1. 改时间后：系统相册、Google 相册/iCloud 同步后的排序与时区一致。
2. `ALL_METADATA` 后：竖拍仍竖直，Display P3 / HDR 不发灰。
3. 修改原图后撤销：原时间、定位、相册排序完整恢复。
4. 100+ 张批量处理中途切后台：保活正常、失败明细可汇总。
5. 从系统相册、微信等第三方 App 分享拉起：直接进入照片编辑二级页，只读来源正确降级。
