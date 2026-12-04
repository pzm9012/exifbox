# 手机端照片时间与 EXIF 修改工具 — 完整规划与执行方案（KMP + Miuix 版）

## 1. 项目定位与技术选型

本项目旨在打造一款面向 Android 与 iOS 的本地化照片时间及 EXIF 元数据管理工具，核心解决相册时间线整理、批量时区修正、隐私信息清理与专业元数据查看/编辑需求。所有文件读写均在设备本地完成，不上传任何用户照片。

### 技术架构总览

* **跨平台 UI 与业务层**：Kotlin Multiplatform（KMP）+ Compose Multiplatform + [Miuix](https://github.com/compose-miuix-ui/miuix)（引入 `miuix-ui`、`miuix-preference`、`miuix-icons-symbol`、`miuix-squircle`、`miuix-nav`，按需可选 `miuix-blur` / `miuix-glass`）。由于 Miuix 当前处于实验阶段，工程中需严格锁定依赖版本。

* **平台抽象层**：基于 KMP `expect / actual` 与 Kotlin Coroutines / `Flow` 直接对接双端能力，零第三方跨语言桥接与序列化损耗。

* **Android 原生层**：直接编写 Kotlin 调用 `MediaStore`（分区存储授权与索引同步）、`AndroidX ExifInterface`（一期主流格式无损写入，预留接口后续可平滑切换为 Exiv2 / Rust UniFFI 以增强 HEIC/RAW/Motion Photo 支持）、`ACTION_SEND` 意图及前台保活服务。

* **iOS 原生层**：Compose Multiplatform 渲染共享 UI，通过 Kotlin/Native ↔ Swift/Obj-C 互操作调用 `PHPickerViewController`、`PhotoKit`（`PHAssetChangeRequest` 原地无损改时间/定位）与 `ImageIO`（`CGImageDestinationCopyImageSource` 无损元数据拷贝）；分享入口采用独立轻量 Swift `Share Extension`。

* **本地持久化**：Room KMP 或 SQLDelight + `kotlinx.serialization`，用于存储“后悔药”元数据快照、批量任务失败清单与用户自定义配置。

## 2. 完整产品需求规格（PRD）

### 2.1 两种打开方式

| 打开方式 | Android 实现方案 | iOS 实现方案 | 权限与写回能力 | 
| ----- | ----- | ----- | ----- | 
| **应用内照片选择器** | 基于 `MediaStore` 查询自建 Compose + Miuix 相册网格（搭配 Coil 3 异步加载缩略图），直接持有真实 `MediaStore` URI | 调用系统原生 `PHPickerViewController`（绑定 `PHPhotoLibrary.shared()`）获取 `assetIdentifier` | 支持单选/多选，持有原图真实引用，完整支持“修改原图”与“存为新图” | 
| **系统照片分享菜单** | 注册 `ACTION_SEND` / `ACTION_SEND_MULTIPLE`（`image/*`），由 `MainActivity` 接收 URI 列表并推入共享状态 | 独立轻量 Swift `Share Extension` 接收图片写入 App Group 容器，通过 URL Scheme 拉起主 App | 若来源为第三方只读 URI 或无 `assetIdentifier`，自动置灰“修改原图”并默认走“存为新图”，同时给出简短提示 | 

> 说明：iOS Share Extension 进程内存上限严格（约 120 MB），严禁在扩展进程内启动 Compose/Skiko 渲染引擎，必须采用“轻量 Swift 扩展中转 + 主 App 处理”模式。

### 2.2 两种查看与编辑模式

平台层读取单张照片时，一次性组装结构化摘要与原始扁平字典返回给共享层，避免切换视图时重复读盘。

1. **可视化视图（面向日常整理）**

   * **时间面板**：展示拍摄时间（`DateTimeOriginal`）、数字化时间（`CreateDate`）、修改时间（`ModifyDate`）、时区偏移（`OffsetTimeOriginal`）及相册显示时间/文件修改时间。默认开启“联动同步所有时间字段 + 自动写入时区”开关，防止本地相册与 iCloud/Google 相册/NAS 解析结果相差 8 小时。

   * **位置面板**：展示解析后的经纬度与逆地理名称（可选），嵌入地图组件支持查看点位、拖拽微调坐标或一键清空定位。

   * **拍摄与文件摘要**：相机品牌与机身型号、镜头型号、焦距、光圈、快门、ISO、闪光灯、分辨率、文件格式、文件体积及是否包含实况/动态信息。

2. **原始数据列表（面向专业用户）**

   * 按元数据标准分组折叠展示：`EXIF`、`TIFF`、`GPS`、`IPTC`、`XMP`、`File/Asset`。

   * 支持按 Tag 名称或值实时关键词搜索、仅看已修改字段过滤、修改项 diff 高亮。

   * 每条 Tag 携带 `isWritable` 标识，只读字段置灰锁定，避免无效写入。

### 2.3 批量处理场景

支持多选照片进入统一批量工作台，覆盖四类高频场景：

1. **相对时间偏移**：对选中照片统一加/减指定的天、小时、分钟、秒（专门解决相机忘记调时区或夏令时错乱）。

2. **统一设置时间（支持按序递增）**：设定一个基准时间，可选“每张按顺序自动递增 N 秒（默认 1 秒）”，确保批量修改后在系统相册中依然保持原有排列顺序。

3. **从文件名自动提取时间**：内置常见命名规则正则并支持预览确认，包括标准相机/手机命名（`IMG_20230501_143022.jpg`）、微信导出时间戳（`mmexport1682922622000.jpg`）、截屏命名（`Screenshot_2023-05-01-14-30-22`）及自定义正则，匹配失败的照片单独标红跳过。

4. **多选差异态编辑**：同时查看多张照片时，所有照片值相同的字段正常展示，值不同的字段显示为“多个值”。提交保存时**仅下发用户本次显式改动过的字段 diff**，绝不覆盖其他照片原本独立的曝光、镜头或定位数据。

### 2.4 隐私清理模块（分项可选）

提供独立的“隐私清理”入口（支持单张与批量），用户可按需精细勾选清理维度：

* **仅清理位置信息**：移除全部 `GPS*` 标签及相册资产关联定位。

* **仅清理时间信息**：清除 EXIF 拍摄/创建/修改时间及子秒/时区标签（并提示用户系统相册可能会回退到文件导入时间）。

* **清理位置 + 设备与软件信息**：移除 GPS、相机品牌/型号、镜头型号、机身序列号、镜头序列号、处理软件（`Software`）及作者/版权字段。

* **清理全部元数据**：清空所有非必要 EXIF/IPTC/XMP/GPS 元数据。

**安全保护红线**：无论勾选哪种隐私清理模式，底层写入器**必须强制保留 `Orientation`（图片方向）、`ICC Profile`（色彩空间配置）以及 HDR 增益图辅助信息**，避免清理后照片倒转或色彩发灰。

### 2.5 两种保存模式

* **修改原图（原地覆写）**

  * **Android**：校验 URI 是否为可写 `MediaStore` 记录；批量调用 `MediaStore.createWriteRequest()` 弹出一次系统授权框；通过 `ContentResolver.openFileDescriptor(uri, "rw")` 原地无损写入元数据；同步更新文件 `lastModified` 以及 `MediaStore` 的 `DATE_TAKEN` / `DATE_MODIFIED`。

  * **iOS**：若仅修改拍摄时间和位置，优先走 `PHAssetChangeRequest.creationDate` / `.location`（完全无损、瞬时生效、100% 保留 Live Photo 与 iCloud 同步状态）；若修改了其他 EXIF 字段，因 PhotoKit 禁止直接覆写原字节流，采用 `PHContentEditingOutput` 以无损编辑方式提交，或引导用户采用“存为新图 + 可选删除原图”。

* **存为新图（导出副本）**

  * **Android**：在临时目录按字节拷贝原图并写入新元数据（严禁解码为 `Bitmap` 重编码），通过 `MediaStore` 插入新记录（`IS_PENDING = 1` → 写入文件流 → 写入 `DATE_TAKEN` → `IS_PENDING = 0`）。

  * **iOS**：使用 `CGImageSource` + `CGImageDestinationCopyImageSource` 无损拷贝图像流并替换元数据字典，再通过 `PHAssetCreationRequest` 入库并显式设置 `creationDate` 和 `location`。

  * **可选联动**：保存新图成功后，支持由用户主动勾选“删除原图”（由系统弹窗二次确认）。

### 2.6 修改原图后的“后悔药”（元数据快照与一键撤销）

原地覆写属于高风险操作，内置轻量级可逆机制：

* **自动快照机制**：每次执行“修改原图”前，先将目标照片当前的完整原始元数据（JSON 格式）、`assetId`/`uri`、文件大小、操作批次 ID 与时间戳写入本地 SQLite，不拷贝原图文件，单条记录仅占数 KB。

* **修改历史与对比**：提供“修改记录”页面，按操作批次分组展示（支持单张与批量批次），点击可查看修改前后的字段对比（Before / After）。

* **一键还原**：支持单张撤销或整批撤销，直接将快照中的原始元数据与时间/定位重新写回对应照片。若原图已被用户在系统相册删除或移动，提示失效并标记记录状态。

* **空间策略**：默认保留最近 100 个操作批次或 30 天内记录，支持手动清空历史。

## 3. UI 与交互设计方案（方案三：单页轻卡片效率流 + Miuix）

### 3.1 视觉规范

* **极简少层级**：去掉多余的底部 Tab Bar 和深层页面跳转，强调“打开 → 单页改 → 保存”三步闭环，尤其契合从系统分享菜单拉起的快修场景。

* **Miuix 设计语言**：使用 `MiuixTheme` + `ThemeController` 跟随系统浅色/深色模式并支持 Monet 动态取色；统一使用 `miuix-squircle` 连续平滑圆角、大留白分组卡片与低对比度分割线，仅用主题色高亮“已修改字段”与主操作按钮。

* **数据排版**：日期时间、时区、经纬度、曝光参数及原始 EXIF Tag 值统一启用等宽数字特性（`fontFeatureSettings = "tnum"`），保证列表纵向对齐、清晰易读。

### 3.2 单页工作台页面结构

1. **顶部紧凑信息条**

   * 左侧展示当前照片缩略图（多选时显示叠层缩略图与“已选 N 张”），中间展示文件名与格式/状态徽章（如 `HEIC`、`Live`、`仅存新图`），右侧放置「重新选图」与「修改历史（后悔药）」图标，将约 80% 纵向空间留给核心编辑区。

2. **主体 3 张核心功能卡片（基于 `miuix-ui` 与 `miuix-preference`）**

   * **时间卡**：展示当前拍摄时间与时区，右侧附“同步全部时间”开关；点击时间行拉起底部 Miuix Sheet，支持在顶部切换「单改时间 / 批量相对偏移 / 按序递增 / 文件名提取」四种模式。

   * **位置卡**：内嵌极简迷你地图预览与经纬度摘要，点击进入全屏地图拖拽选点，右上角提供一键清空定位按钮。

   * **参数与原始数据卡**：默认展示精简拍摄参数（机身、镜头、焦距、光圈、快门、ISO）；卡片右上角提供「原始数据」切换按钮，点击原地展开或推入带搜索栏和分组折叠的完整 EXIF/IPTC/XMP 列表（支持只看已改项与只读锁标识）。

3. **底部悬浮操作栏**

   * 左侧为「隐私清理」快捷胶囊（点击拉起分项勾选 BottomSheet：位置 / 时间 / 位置+设备 / 全部），右侧为高对比度「保存」主按钮（点击拉起保存方式 BottomSheet：修改原图 / 存为新图，自动附带只读降级提示与快照保护说明）。

### 3.3 双端原生控件与交互融合

| 交互模块 | Android 实现 | iOS 实现 | 
| ----- | ----- | ----- | 
| **照片选择器** | Miuix 风格自建相册网格（`MediaStore` + Coil 3） | 调起系统原生 `PHPickerViewController` | 
| **底部抽屉与弹窗** | Miuix BottomSheet / Dialog（贴合 HyperOS 动效与预测性返回） | Miuix BottomSheet / Dialog（保持单页统一效率体验） | 
| **日期与时间选择** | Miuix 滚轮 `NumberPicker` 组合面板（可按需切原生 Picker） | Miuix 滚轮面板或通过 `UIKitView` 嵌入原生 `UIDatePicker` | 
| **系统权限与覆盖确认** | `MediaStore.createWriteRequest()` 系统授权弹窗 | `PHPhotoLibrary` 系统权限与删除二次确认弹窗 | 
| **分享菜单进入** | 直接复用同一单页工作台并带入分享 URI | Share Extension 中转后拉起主 App，直接进入同一单页工作台 | 

## 4. 技术与平台边界规范

### 4.1 媒体格式能力矩阵

| 媒体格式 | 查看元数据 | 修改原图 | 存为新图 | 特殊处理规范 | 
| ----- | ----- | ----- | ----- | ----- | 
| **JPEG / JPG** | 完整支持 | 支持 | 支持 | 主力格式，全程无损修改 EXIF/XMP/IPTC 字节段 | 
| **HEIC / HEIF** | 完整支持 | iOS 支持；Android 视底层库而定 | 支持 | Android `ExifInterface` 对 HEIC 写入支持有限，一期先支持只读/存为新图，后续按需引入 Exiv2/Rust 补齐原地写入 | 
| **iOS Live Photo** | 完整支持 | 仅改时间/定位时完整保留实况 | 仅导出静态帧（需弹窗提示） | 改时间/定位必须走 `PHAssetChangeRequest`；改其他 EXIF 时明确提示可能丢失实况视频 | 
| **Android 动态照片（Motion Photo）** | 完整支持 | 谨慎处理 | 谨慎处理 | JPEG 尾部拼接了 MP4 视频流，写入前检测 XMP `GCamera:MotionPhoto` 标记，确认写入库不会截断尾部视频，否则提示用户或降级保护 | 
| **PNG / WebP** | 支持 | 有限支持 | 支持 | PNG 仅在支持 `eXIf` chunk 的环境下写入，界面清晰提示兼容性 | 
| **RAW（DNG/ARW/CR3）** | 只读查看 | **禁用（防损坏）** | 可选导出或禁用 | 一期锁定为只读查看，避免直接覆写破坏厂商私有 MakerNote | 
| **视频（MP4 / MOV）** | 一期过滤 | 一期不支持 | 一期不支持 | 选择器默认仅筛选图片类型，避免用户误选视频后操作失败 | 

### 4.2 “创建时间”与“修改时间”的系统底层限制

* **Android（非 Root）**：Linux/Android 文件系统的 `birthtime`/`ctime`（inode 创建时间）无法通过标准 API 修改。实际可修改的是 **EXIF 时间字段 + `MediaStore.DATE_TAKEN` + 文件 `lastModified`（修改时间）**。

* **iOS**：普通应用无法访问相册文件的底层文件系统时间戳，系统相册完全依赖 **`PHAsset.creationDate` 与文件内 EXIF 时间**。

* **UI 文案规范**：界面统一使用“拍摄时间 / 相册显示时间 / 文件修改时间”等准确表述，不承诺修改系统底层不可写的 inode 创建时间。

### 4.3 iCloud 云端照片与弱网处理

* iOS 开启“优化 iPhone 储存空间”后，大量照片本地仅有低清缩略图。

* 仅改时间/定位走 `PHAssetChangeRequest` 时无需下载原图；读取完整原始 EXIF 或执行 `ImageIO` 写入时，必须配置 `PHImageRequestOptions.isNetworkAccessAllowed = true`，通过 Kotlin `Flow` 向 Compose UI 推送下载进度，并支持取消下载与无网错误兜底提示。

### 4.4 HDR 增益图与色彩空间保真

* 现代旗舰手机直出的照片普遍带有 Display P3 色彩配置（ICC Profile）与 HDR 增益图（Apple HDR / Android Ultra HDR Gain Map）。

* 所有修改与另存操作严禁走 `BitmapFactory` / `UIImage` 解码重压缩路径，必须基于容器级元数据修改（`ExifInterface` / `ImageIO` `CGImageDestinationCopyImageSource` / Exiv2），确保辅助图和色彩配置零丢失。

### 4.5 地图坐标系偏移处理（WGS-84 与 GCJ-02）

* EXIF 标准规定 `GPSLatitude` / `GPSLongitude` **必须以 WGS-84 坐标系存储**。

* 若可视化地图采用国内图源（高德/腾讯等 GCJ-02 坐标系），在地图展示前执行 `WGS-84 → GCJ-02` 转换，用户拖拽选点回写 EXIF 前执行 `GCJ-02 → WGS-84` 逆转换（同时做好中国大陆边界判断，海外区域直接透传 WGS-84）。

### 4.6 大批量处理的中断、容错与后台保活

* **逐张容错**：批量修改（如 200 张图）采用逐张独立处理机制，单张失败（文件损坏、权限拒绝、云端超时）记录错误原因并继续处理下一张，结束后展示汇总报告（成功 N 张、失败 M 张及失败明细与一键重试）。

* **后台保活**：

  * Android 批量超过阈值（如 > 20 张）时，启动前台服务（Foreground Service）并在通知栏展示实时进度，防止切后台被杀进程。

  * iOS 通过 `UIApplication.beginBackgroundTask` 申请后台执行窗口，若剩余时间不足则安全暂停并提示用户回到前台继续。

## 5. KMP 工程结构与核心接口设计

### 5.1 推荐目录结构

```
photo-exif-editor/
├── composeApp/
│   └── src/
│       ├── commonMain/kotlin/com/app/exif/
│       │   ├── app/                  # MiuixTheme、ThemeController、导航与分享入口路由
│       │   ├── domain/
│       │   │   ├── model/            # @Serializable 元数据、补丁、保存结果模型
│       │   │   ├── repository/       # PlatformExifRepository & SnapshotRepository 接口
│       │   │   └── usecase/          # 批量偏移、文件名正则提取、WGS84/GCJ02 转换
│       │   ├── data/
│       │   │   └── db/               # Room KMP / SQLDelight 后悔药快照数据库
│       │   └── ui/
│       │       ├── workbench/        # 方案三单页轻卡片工作台（顶栏 + 3卡 + 悬浮栏）
│       │       ├── rawtags/          # 原始数据列表（分组折叠、搜索、diff 高亮）
│       │       ├── sheets/           # 时间/批量 Sheet、隐私清理 Sheet、保存模式 Sheet
│       │       └── history/          # 修改历史与一键撤销页
│       ├── androidMain/kotlin/com/app/exif/
│       │   ├── platform/             # AndroidExifRepository（MediaStore + ExifInterface）
│       │   ├── picker/               # MediaStore 相册查询与缩略图加载
│       │   ├── share/                # ACTION_SEND 意图处理
│       │   └── service/              # BatchForegroundService 前台保活服务
│       └── iosMain/kotlin/com/app/exif/
│           ├── platform/             # IosExifRepository（PhotoKit + ImageIO 互操作）
│           ├── picker/               # PHPickerViewController 桥接封装
│           └── share/                # App Group 导入容器读取
└── iosApp/
    ├── iosApp/                       # Swift 入口（URL Scheme 回调转发）
    └── ShareExtension/
        └── ShareViewController.swift # 极简 Swift 分享扩展（不启动 Compose 引擎）

```

### 5.2 核心共享数据模型与平台抽象接口（Kotlin）

```
@Serializable
enum class SaveMode { MODIFY_ORIGINAL, SAVE_AS_NEW }

@Serializable
enum class PrivacyCleanPreset {
    LOCATION_ONLY,
    TIME_ONLY,
    LOCATION_AND_DEVICE,
    ALL_METADATA,
}

@Serializable
data class PhotoAssetRef(
    val id: String,
    val uriOrPath: String,
    val fileName: String,
    val mimeType: String,
    val canModifyOriginal: Boolean,
    val isLiveOrMotionPhoto: Boolean,
    val isCloudAsset: Boolean,
)

@Serializable
data class StructuredMetadata(
    val dateTimeOriginal: String? = null,
    val createDate: String? = null,
    val modifyDate: String? = null,
    val offsetTimeOriginal: String? = null,
    val assetCreationEpochMs: Long? = null,
    val latitudeWgs84: Double? = null,
    val longitudeWgs84: Double? = null,
    val make: String? = null,
    val model: String? = null,
    val lensModel: String? = null,
    val exposureTime: String? = null,
    val fNumber: String? = null,
    val iso: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
    val fileSizeBytes: Long? = null,
)

@Serializable
data class RawMetadataTag(
    val group: String,
    val key: String,
    val displayValue: String,
    val rawValue: String,
    val isWritable: Boolean,
)

@Serializable
data class PhotoMetadataBundle(
    val asset: PhotoAssetRef,
    val structured: StructuredMetadata,
    val rawTags: List<RawMetadataTag>,
)

@Serializable
data class MetadataPatch(
    val newDateTimeOriginal: String? = null,
    val newOffsetTime: String? = null,
    val syncAllTimeFields: Boolean = true,
    val clearLocation: Boolean = false,
    val newLatitudeWgs84: Double? = null,
    val newLongitudeWgs84: Double? = null,
    val privacyPreset: PrivacyCleanPreset? = null,
    val rawTagOverrides: Map<String, String> = emptyMap(),
    val rawTagRemovals: List<String> = emptyList(),
)

@Serializable
data class SaveResult(
    val assetId: String,
    val success: Boolean,
    val newAssetId: String? = null,
    val errorCode: String? = null,
    val errorMessage: String? = null,
)

interface PlatformExifRepository {
    suspend fun readMetadata(
        asset: PhotoAssetRef,
        onCloudDownloadProgress: ((Float) -> Unit)? = null,
    ): PhotoMetadataBundle

    suspend fun requestWritePermission(assets: List<PhotoAssetRef>): Boolean

    suspend fun applyMetadataPatch(
        asset: PhotoAssetRef,
        patch: MetadataPatch,
        mode: SaveMode,
    ): SaveResult

    suspend fun restoreSnapshot(
        asset: PhotoAssetRef,
        beforeBundle: PhotoMetadataBundle,
    ): SaveResult
}

```

### 5.3 “后悔药”本地数据库表结构（Room KMP / SQLDelight）

* **`edit_batches`（操作批次表）**

  * `batch_id` (TEXT PK)、`created_at` (INTEGER)、`operation_type` (TEXT：`single_edit` / `batch_offset` / `privacy_clean`)、`summary` (TEXT)、`total_count` (INTEGER)、`reverted` (INTEGER)。

* **`edit_snapshots`（单图元数据快照表）**

  * `snapshot_id` (TEXT PK)、`batch_id` (TEXT FK)、`asset_id` (TEXT)、`uri_or_path` (TEXT)、`file_name` (TEXT)、`before_metadata_json` (TEXT)、`after_metadata_json` (TEXT)、`status` (TEXT：`applied` / `reverted` / `asset_missing`)。

## 6. 分阶段执行路线与验收清单

### Milestone 1：KMP + Miuix 工程骨架与单图闭环（约 1–2 周）

* 初始化 KMP + Compose Multiplatform 工程，集成锁定版本的 `miuix-ui`、`miuix-preference`、`miuix-icons-symbol`、`miuix-squircle` 与 `miuix-nav`。

* 实现双端应用内选图（Android `MediaStore` 网格 / iOS `PHPickerViewController`）。

* 搭建方案三“单页轻卡片工作台”UI（顶部紧凑条 + 3 张核心卡片 + 原始数据列表切换 + 底部悬浮操作栏）。

* 跑通双端单图 JPEG/HEIC 的“修改原图”与“存为新图”，验证系统相册时间线排序同步生效。

### Milestone 2：批量场景、隐私清理与后悔药（约 1–2 周）

* 实现多选态差异视图与增量 diff 下发机制。

* 完成时间 BottomSheet 内的“批量相对偏移、统一设时间按序递增、文件名正则提取（含预览页）”。

* 实现隐私清理 BottomSheet（位置 / 时间 / 位置+设备 / 全部），并通过真机验证方向与 ICC Profile 完整保留。

* 接入 Room KMP / SQLDelight 快照库，完成“修改历史”页面、Before/After 对比与单张/整批一键撤销。

### Milestone 3：平台边界加固（约 1 周）

* 接入 iOS iCloud 云端原图下载进度回调与离线兜底提示。

* 落实格式能力矩阵（屏蔽 RAW 原地写、检测 Android Motion Photo 与 iOS Live Photo 并做策略分流与提示）。

* 接入位置卡迷你地图与全屏选点，补齐 WGS-84 ↔ GCJ-02 坐标系转换校验。

* 实现大批量保存逐张容错汇总报告、Android 前台服务保活与 iOS `beginBackgroundTask` 后台保护。

### Milestone 4：系统分享入口与真机回归测试（约 1 周）

* 完成 Android `ACTION_SEND` / `ACTION_SEND_MULTIPLE` 接入与只读 URI 降级逻辑。

* 完成 iOS 独立 Swift `Share Extension` + App Group 容器中转 + URL Scheme 拉起主 App 流程。

* 执行真机验收测试矩阵：

  1. 改完时间后，检查系统自带相册、Google 相册/iCloud 同步后的排序与时区是否一致。

  2. 隐私清理“全部元数据”后，竖拍照片是否仍保持竖直、Display P3 与 HDR 照片是否发灰。

  3. 修改原图后执行“后悔药”撤销，验证原时间、定位、相册排序是否完整恢复。

  4. 批量处理 100+ 张照片中途切后台，验证保活与失败明细汇总是否正常。

  5. 从系统相册、微信等第三方 App 通过分享菜单拉起，验证是否直接进入单页工作台并正确对只读来源降级为“存为新图”。