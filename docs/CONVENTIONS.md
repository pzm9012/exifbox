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

## 5. UI 与主题（Miuix / Material 3 Expressive / COUI 三引擎）

- 三套引擎：`Miuix 0.9.5-rc06`（默认）+ `Material 3 Expressive`（`org.jetbrains.compose.material3:1.13.0` + `com.materialkolor:material-color-utilities:6.1.0`）+ `COUI 2.2.0`（ColorOS 17 风格）。主题入口只有 `ExifBoxTheme(appearance)`（`ui/theme/AppTheme.kt`）：Material 挂 `MaterialExpressiveTheme` + `MotionScheme.expressive()`，COUI 挂真实 `COUITheme`，两者都把 `colorScheme` / 排版 / `LocalIndication` / `LocalOverscrollFactory` 精确桥接到 `MiuixTheme`，因此页面里的 `MiuixTheme.*` 原语在三种风格下都成立。新增/调整颜色或字号必须改 `toMiuixColors` / `toMiuixTextStyles`，并由 `AppThemeBridgingTest` 兜底。
- 配色链路只有一条：Material 与 COUI 的 Monet 都由 `buildMaterialColorScheme` / `buildCouiMonetColors`（material-color-utilities 6.1.0）生成，**不要**改回 COUI 内置 `colorsFromSeed`（5.0/6.1 ABI 冲突，见 LEARNINGS G8）；COUI 以 `lightColors`/`darkColors` 注入。首帧窗口底色走 `appearanceLaunchBackgroundArgb(...)`，与引擎实际页面底色同源（Miuix 白/#242424、COUI 灰/#000、Material `surfaceContainer`），不要在 `MainActivity` 里另写 `when`。
- Material 的组件实现集中在 `MaterialExpressiveComponents.kt`（900+ 行）与 `MaterialIcons.kt`（内置 Rounded 图标，**不要**引入 `material-icons-extended`）；`AppTopAppBar(color = ...)` 在 Material 下同样生效（仅毛玻璃时被透明色覆盖）。
- **页面禁止直接使用 Miuix/Material/COUI 组件**：一律走 `ui/theme/AppComponents.kt` 的 `App*` 封装（Material 3 Expressive 实现拆分在 `MaterialExpressiveComponents.kt` 与 `MaterialIcons.kt`）。例外只有 `Text` 原语与按风格差异化处理的绘制（如 COUI/Material 下不画卡片内手动分割线）。
- 风格判断只读 `LocalThemeStyle`（`ThemeStyle.isCoui` / `ThemeStyle.isMaterial`）；不要用平台、SDK 版本或开关判断风格。
- 导航：`EditorRoute : @Serializable sealed interface`（`Workbench` / `PhotoEditor` / `GalleryPicker` / `RawTags` / `History` / `Settings` / `About`），`rememberNavBackStack` + `NavDisplay`。导航框架与预测性返回仍由 `miuix-nav` 提供（COUI / Material 都没有 nav 模块），**转场按主题选择**（`rememberThemeRouteTransition()`：COUI 用 `ThemeTransitions.CouiRouteTransition`、Material 用 `MaterialRouteTransition`、其余用 `NavTransitions.MiuixDefault`；新增主题时在这里加一套，不要改全局默认）**转场圆角**统一走 `NavDisplayEffects`：半径取 `rememberNavSystemCornerRadius()`（跟随设备屏幕圆角，读不到/非 Android 为 0 → 不裁剪），集合按几何选（横向滑入用 `Leading`，缩放卡片用 `All`），见 `rememberThemeNavEffects()`。**首屏重的二级页不要在转场里组合重内容**：数据提交前 `awaitNavigationSettled()`（`LocalNavTransitionScope.isRunning` + 超时兜底），转场期间只保留顶栏与加载指示，内容等停稳再出；这段等待是产品接受的取舍，临时提速请走「进页前预取」（宿主 `async` 发起、页面 `await` 复用、消费一次即失效；首屏查询统一走 `ui/picker/GalleryFirstPage.kt` 的 `loadGalleryFirstPage()`，不要在页面和宿主各写一套），不要改全局转场（见 LEARNINGS H1）。
- 编辑页返回：有未保存修改先弹 `DiscardChangesDialog`；无修改直接清空选区回首页；保存中禁止返回、撤销与恢复。
- 编辑状态：所有 `pendingPatch` / `batchTimePlan` 修改必须走 `WorkbenchUiState.applyEdit`；新编辑清空 redo 栈，保存结束清空两栈。
- 照片入口：设置页支持 `APPLICATION`（应用内相册，**默认**）/ `DOCUMENTS`（系统文件选择器）/ `SYSTEM`（系统照片选择器）三种模式；系统照片选择器只有只读 `picker` URI；能力位一律以 `canModifyOriginal` 为准。
- 顶部标题统一 `AppTopAppBar`（`largeTitle` + `rememberAppScrollBehavior()` + 内容 `nestedScroll`），展开时左上大标题、滚动收起为居中标题；Android 主题必须继承 NoActionBar（见 `themes.xml`），禁止原生 ActionBar。
- 顶部动作菜单用 `AppOverlayIconDropdownMenu`；返回按钮用 `BackNavigationIcon`；新页面路由加进 `EditorRoute`。
- 顶栏毛玻璃：Miuix 走 `BlurredTopBarBox(backdrop = rememberTopBarBackdrop())` + `topBarContainerColor` + `applyTopBarBackdrop`，COUI 另需把 `backdrop` 传给 `AppTopAppBar(backdrop = ...)`；COUI 浅色与深色均启用凝光，捕获层 `onDraw` 必须先铺不透明 `backgroundWithCard`（否则 `coui-blur` 着色器反预乘会产生深色粗描边或浅灰带）。COUI 下 `BlurredTopBarBox` 直接渲染 `content()`，不加外层 `clipToBounds()` 或额外 24dp `Spacer`，交由 `CouiTopAppBar`/`CouiSmallTopAppBar` 内置 `BarClipShape` 处理 24dp 渐隐溢出。
- COUI 材质只在 `isCouiMaterialSupported()` 为真时启用（Android 13+ 且 RuntimeShader 可用）；`coui-blur` 的 AAR minSdk 是 33，靠 `tools:overrideLibrary` 放行，**新增任何 coui-blur API 都必须经过这个守卫**，否则会在 Android 12 及以下崩类加载。
- 图标：通用操作图标统一走 `App*Icon`（`AppMoreIcon` / `AppSearchIcon` / `AppCheckIcon` / `AppUndoIcon` / `AppRedoIcon` / `AppClearIcon` / `AppSaveIcon` / `AppHistoryIcon` / `AppFilterIcon` / `AppLockIcon` / `AppEditIcon`）；Material 使用轻量内置 `MaterialRoundedIcons`（避免引入 `material-icons-extended`），COUI 优先用 9 个原生 `COUIIcons.Basic.*`，其余回退 `MiuixIcons.Symbol.*`。
- 弹窗/抽屉统一 `AppWindowDialog`，挂在 `NavDisplay` 同级、始终组合用 `show` 控制；COUI 下是窗口级 `CouiWindowDialog`（可开材质描边，窗口级毛玻璃需要 OverlayDialog 宿主，当前**不做**，对话框为实心面板）。**已知边界**：Material 用 `AlertDialog`，显隐是即时的、没有 Miuix/COUI 的进场动画；`AppNumberPicker` 在 Material 下仍渲染 Miuix 滚轮（M3 无等价组件，靠桥接配色对齐），这两项属可接受混搭，不要为对齐再引入第三方 picker。
- 底部操作栏 `navigationBarsPadding()`、无 `bottomBar` 时用 `paddingValues.calculateBottomPadding()` 写进 `contentPadding`、顶部安全区交给 `TopAppBar` 默认 insets，规则不变。
- 列表滚动配合 `Modifier.appOverScrollVertical(...)` 与 `overscrollEffect = rememberAppOverscrollEffect()`（Material 启用 Android 原生边缘拉伸形变，Miuix/COUI 禁用默认拉伸交由 `appOverScrollVertical` 处理）。
- 列表页统一分组排版：`LazyColumn` 水平 0dp、顶部/底部额外留白 `+ 8.dp`；`AppSmallTitle` 用默认内边距；卡片水平边距统一 `appCardHorizontalPadding()`（Miuix 12dp / COUI 16dp），圆角 `appCardCornerRadius()`，不要写死 12/16。
- 设置项：`AppOverlayDropdownPreference(showValue = true)` / `AppArrowPreference` / `AppSwitchPreference` / `AppCheckboxPreference` / `AppRadioButtonPreference`；右侧附加信息用 `AppPreferenceEndValueText` 或 `endActions`。
- 数字（时间、坐标、曝光、Tag 值）统一加 `fontFeatureSettings = "tnum"`；文案与可用性规则（深浅色、字体缩放、破坏性操作确认）不变。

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
