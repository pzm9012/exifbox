# CONVENTIONS.md — 编码与协作约定

本文件约束「怎么写」。产品范围见 [`PROJECT.md`](./PROJECT.md)，构建与验证见 [`WORKFLOW.md`](./WORKFLOW.md)。
若代码与本文冲突，先判断是代码该改，还是本文过时——两者都要在同一个提交里对齐。

## 1. 通用

- 注释、KDoc、UI 文案、提交正文用**中文**；标识符、包名、commit type 用英文。
- 包名固定 `com.fmyron.exifbox`；共享库 Android namespace 为 `com.fmyron.exifbox.shared`。新增代码按职责归包：
  `app`（应用装配/导航）、`domain`（模型与接口）、`domain/usecase`（纯逻辑）、`ui/<screen>`、`platform`、`picker`、`share`。
- 一个文件一个主职责。可复用的 UI 原子组件放 `ui/components`，页面级组件放 `ui/<screen>`。
- 平台无关的新逻辑优先放 `commonMain`；只有真正依赖平台 API 才进 `androidMain` / `iosMain`。
- 不引入未经确认的新依赖；版本只在 `gradle/libs.versions.toml` 增加，模块里用 `libs.*` 别名引用。
- 公共 API（接口、领域模型、公共 Composable）写清用途与平台差异；内部实现不写「显而易见」的注释。

## 2. Kotlin 与领域模型

- 领域模型用 `@Serializable data class` + 默认值，保证 iOS/Android 共享与序列化一致。
- 时间统一为 EXIF 字符串 `yyyy:MM:dd HH:mm:ss`；**应用不提供时区编辑**，`OffsetTime*` 只读，需要「本地墙钟 ↔ 时间戳」换算时一律用 `currentUtcOffsetMinutes()`（设备当前时区），不要在 commonMain 里写死 `+08:00`；也**不要**把 `java.time` / `Instant` 引入 `commonMain`。
- 坐标统一以 WGS-84 存储（`latitudeWgs84` / `longitudeWgs84`），GCJ-02 只存在于展示层。
- 时间解析、闰年校验、文件名提取、坐标转换一律复用 `domain/usecase`（`ExifDateTimeUtils`、`FilenameTimeParser`、`CoordTransform`），禁止各端各写一套。
- 写回结果用 `SaveResult` 表达失败（`errorCode` + 面向用户的中文 `errorMessage`）；仓库实现不把业务异常抛给 UI。读取失败可以抛，由上层 `runCatching` 兜底。
- 金额/坐标/尺寸等展示格式化放在 state 或工具函数里，不散落在 Composable 中。

## 3. 状态管理与数据流

- 状态是不可变 `data class`；UI 只通过 `state = state.copy(...)` 更新，不持有可变集合。
- 派生显示逻辑写成计算属性或 `fun displayXxx()`（参考 [`WorkbenchState.kt`](../composeApp/src/commonMain/kotlin/com/fmyron/exifbox/ui/workbench/WorkbenchState.kt)），这样可以在 `commonTest` 里直接测。
- 用户编辑先落 `pendingPatch`（只装 diff），**保存成功才清空**；失败保留 patch 供重试。
- 批量：值相同直接展示，不同展示「多个值」；提交时只下发被显式改过的字段，绝不整包覆盖。
- 批量时间由 UI 产出 `BatchTimePlan`，逐张换算统一走 `domain/usecase/BatchTimePlanner`；不要在 Composable 或平台层各自算时间。
- 批量保存必须逐张组装 patch：时间未匹配不能丢弃其他编辑；部分失败时只保留失败项重试，避免重复写入已成功的照片。
- 副作用（读图、写回、权限）在 `rememberCoroutineScope().launch` 或 `LaunchedEffect` 中执行，Composable 主体保持无副作用。
- 分享/外部事件用 `eventId` 区分同一份数据的重复投递（避免同一个 Intent 被重复加载）。

## 4. 平台层

- 平台能力通过 `PlatformExifRepository` / `PlatformGallerySource` 暴露，Android、iOS 各一个实现；新增能力先改 common 接口，两端当次一起实现（可返回明确错误码，不留空 TODO）。
- 需要 Activity/UI 上下文的异步操作（权限、`IntentSender`）用 host 接口 + `suspend`：
  `AndroidWritePermissionHost` / `AndroidReadPermissionHost` 由 `MainActivity` 用 `CompletableDeferred` + `registerForActivityResult` 实现。仓库层**不得**持有 Activity。
- Android：权限申请、`MediaStore` 查询与写入只出现在 `MainActivity` / `platform` / `picker`；UI 层不做权限判断，能力位由 `PhotoAssetRef.canModifyOriginal` 携带。
- Android 原图原地写必须用可写文件描述符（`openFileDescriptor(uri, "rw")` + `ExifInterface(fd)`）；只读流构造的 `ExifInterface` 不能保存。
- iOS：Kotlin/Native 互操作遵守内存规则——`CFBridgingRetain` 与 `CFRelease` 配对，`CFBridgingRelease` 转移所有权后不再释放；ImageIO 每条失败路径都要释放中间对象，避免泄漏或过度释放崩溃。
- iOS 能力差异（PhotoKit 不能改原字节流等）在仓库层返回带 `errorCode` 的结果，由 UI 决定置灰或提示，不要把错误留给用户点击后才发现。
- 平台相关常量（RAW 扩展名、受保护 Tag、App Group ID、URL Scheme）集中在对应文件的 `companion object` / 常量里，不要散落魔法字符串。

## 5. UI 与 Miuix

- 主题只创建一个 `ThemeController(ColorSchemeMode.System, keyColor = ...)`（跟随系统深浅色，蓝色 `keyColor` 现为 `0xFF3482FF`；动态取色 `MonetSystem/MonetLight/MonetDark` 保留为候选）；页面颜色一律取 `MiuixTheme.colorScheme.*`，文字取 `MiuixTheme.textStyles.*`，不写死色值。
- 导航：`EditorRoute : @Serializable sealed interface`（`Workbench` 首页 / `PhotoEditor` / `GalleryPicker` / `RawTags` / `History` / `Settings` / `About`），用 `rememberNavBackStack` + `NavDisplay`；首页只负责选图与二级入口，编辑相关界面全部放 `PhotoEditor`。
- 编辑页返回：有未保存修改时先弹 `DiscardChangesDialog`（取消 / 放弃，灰色按钮）；无修改直接清空选区回首页。保存中禁止返回、撤销与恢复。
- 编辑状态：所有 `pendingPatch` / `batchTimePlan` 修改必须走 `WorkbenchUiState.applyEdit`，以便撤销/重做栈生效；新编辑清空 redo 栈，保存结束清空两栈。
- 照片入口：设置页支持 `APPLICATION`（应用内相册，**默认**）/ `DOCUMENTS`（系统文件选择器）/ `SYSTEM`（系统照片选择器）三种模式；系统照片选择器返回只读 `picker` URI（只能存为新图），文件选择器的 `media.documents` URI 可还原成 MediaStore URI 后按需弹窗授权原地写，能力位一律以 `canModifyOriginal` 为准。
- 顶部标题统一用 Miuix `TopAppBar`（`largeTitle` + `MiuixScrollBehavior` + 内容 `nestedScroll`），展开时左上大标题、滚动收起为居中标题；Android 主题必须继承 NoActionBar（见 `androidApp/src/main/res/values/themes.xml`），禁止原生 ActionBar 与自绘标题叠加，也不再使用 `SmallTopAppBar`。
- 顶部动作菜单用 `OverlayIconDropdownMenu` + `MiuixIcons.Symbol.More`；设置/关于等二级页沿用 `TopAppBar` 大标题与返回按钮，新页面路由加进 `EditorRoute`。
- 底部操作栏调用 `navigationBarsPadding()` 延伸并避让手势提示线；没有 `bottomBar` 的滚动列表**禁止**在列表容器上加 `navigationBarsPadding()`（会截断视口导致手势提示线底部纯色），而是依赖 `Scaffold` 传入的 `paddingValues.calculateBottomPadding()` 写进 `contentPadding(bottom = ...)` 实现沉浸滚动。顶部安全区交给 `TopAppBar` 的默认 insets，不要重复加。
- 列表滚动统一配合 `Modifier.overScrollVertical(...)` 与 `overscrollEffect = null`（带 `MiuixScrollBehavior` 时同步回传 `scrollBehavior.state.overscrollOffset = it`），保证短列表与长列表均具备一致的 Miuix 物理回弹。
- 顶栏毛玻璃统一走 `BlurredTopBarBox(backdrop = rememberTopBarBackdrop())` + `topBarContainerColor`/`applyTopBarBackdrop`，不要在页面里直接调 `textureBlur` / `rememberLayerBackdrop`（`miuix-blur` 的 minSdk 是 33，见 LEARNINGS A13）。
- 照片入口由 `PhotoPickerOptions` 控制：默认应用内置选择器（应用内相册），设置页可切「系统文件选择器」或「系统照片选择器」；是否可原地写只看 `canModifyOriginal`，不要按选择器类型硬编码假设。
- 照片选择器默认值/编解码统一走 `PhotoPickerDefaults`（commonMain，可单测），平台只负责持久化；`PhotoPickerOptions` 是 UI 配置，放在 `ui/settings`，不要放回 domain。
- 照片编辑页顶栏不带标题（`title = ""`、`expandable = false`）：左侧返回/撤销/恢复，右侧添加照片/设置菜单与保存图标，保存用 `MiuixIcons.Symbol.Save`。
- 所有列表页统一按 Miuix 默认分组排版：`LazyColumn` 水平 0dp、顶部/底部额外留白 `+ 8.dp`（基于 `paddingValues` 实现沉浸滚动），`SmallTitle` 用默认 `insideMargin(28.dp, 8.dp)`，`Card` 自己加 `horizontal = 12.dp` 与 `bottom = 12.dp`，让标题与卡片正文都落在 28dp。
- `TopAppBar` 按钮直接复用 `TopAppBarDefaults` 默认的 16dp 边距（不给子按钮额外叠 `padding(start/end)`）；`WindowBottomSheet` 根容器不额外加水平 padding，直接复用默认 24dp 内边距。
- 设置页需要“当前值 + 二级选择”时用 `OverlayDropdownPreference(showValue = true)`，当前值会自动显示在右侧；普通设置项用 `ArrowPreference`，需要右侧附加信息时用 `endActions`（如关于页的 `v0.1.0`），不要塞进 summary。
- 弹窗/抽屉统一 `WindowBottomSheet` / `WindowDialog`，**始终组合、用 `show` 控制显隐**（保留退出动画与系统返回拦截），挂在 `NavDisplay` 同级，不要按条件销毁。
- 图标用 `MiuixIcons.Symbol.*` + `rememberSymbolPainter`；圆角用 `squircleClip` / `squircleBorder`；页面留白与分组遵循现有卡片结构。
- 数字（时间、坐标、曝光、Tag 值）统一加 `fontFeatureSettings = "tnum"`，保证纵向对齐。
- 文案规范：用「拍摄时间 / 相册显示时间 / 文件修改时间」区分，**不得承诺修改系统底层创建时间**；格式受限时说明原因与替代路径（如「请选择存为新图」）。
- 可用性：跟随系统深浅色；列表与输入框要能接受字体缩放；主操作按钮不用纯色硬编码；破坏性操作（清空定位、撤销批次）保留二次确认或明确反馈。
- 列表页（原始 Tag、相册网格、历史）用 `LazyColumn` / `LazyVerticalGrid` + `remember` 做过滤缓存，不在 Composable 里做重计算。

## 6. 图片与缩略图

- 缩略图只走 `PhotoThumbnail` 的 expect/actual：Android 用 Coil 3，iOS 用 `PHImageManager` / ImageIO 转 `ImageBitmap`。
- 全屏查看传 `highResolution = true`：Android 必须用带 `size()` 的 `ImageRequest`（2048 边长），iOS 必须走 ImageIO 降采样，禁止在查看器里全尺寸解码。
- 内置相册分页与文件夹筛选统一走 `GalleryPaging`（`append` / `folders` / `withAllFolder`）：每页 `PlatformGallerySource.DEFAULT_PAGE_SIZE` 张，滚到底部续页；文件夹清单由 `loadGalleryFolders()` 向平台全量查询（不是从已加载照片推导），选中后按 `bucketId` 重新分页；不做「只显示最近 N 张」的硬上限。
- 禁止为了展示缩略图而解码全尺寸原图；也禁止把解码后的位图交给写回路径（写回只允许字节级/容器级操作）。

## 7. 测试

- 必须覆盖：时间解析与闰年、文件名规则（含时间戳时区换算）、坐标转换、状态展示逻辑、保存计划与相册分页合并。
- 测试类名 `<被测类>Test`，方法名用英文小驼峰描述行为（现有风格：`parsesWechatTimestampIntoExifDateTime`）。
- 平台仓库、权限流程、真实文件写回**不写假 mock 充当验收**——这类项进 [`WORKFLOW.md`](./WORKFLOW.md) 的真机清单。
- 修 bug 时先补一条能复现的用例（可行时），再修。

## 8. 提交与评审

- 提交标题：`<type>: <祈使句描述>`，type 取 `feat` / `fix` / `refactor` / `test` / `docs` / `build` / `chore`。
  例：`fix: 修复 iOS 仅改时间时仍走另存新图`。
- 一次提交只做一件事；格式化、重排不要夹带逻辑改动。
- 提交前确认 `:composeApp:testAndroidHostTest` 与 `:androidApp:assembleDebug` 通过；iOS 改动需在 macOS 侧确认编译。
- 文档更新与代码放在同一提交，方便评审时对照。

## 9. 文档维护

- 代码细节不复制进文档，用路径引用（例如 `composeApp/src/.../AndroidExifRepository.kt`），避免双份事实源漂移。
- 推进状态写 [`PROGRESS.md`](./PROGRESS.md)；可复用的平台结论写 [`LEARNINGS.md`](./LEARNINGS.md)；不要新建散落的 md 文件。
- 判断一条经验是否值得进 LEARNINGS：换个任务还会复用到吗？只写「现象 → 原因 → 做法」，一次性调试过程不写。
