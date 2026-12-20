# AGENTS.md

**ExifBox**（仓库名 `exifbox`）是 Android / iOS 的**本地照片时间与 EXIF 元数据编辑器**：Kotlin Multiplatform + Compose Multiplatform + Miuix 单代码库，可改拍摄时间、定位、原始 Tag，做分项隐私清理，支持原地写回与另存新图。**不提供时区编辑**（`OffsetTime*` 只读不写，换算一律用设备当前时区）。**所有读写都在设备本地完成，不上传任何照片。**

**动手前先读完本文件**；需要细节时按下表打开 `docs/` 里的专题文档。文档与代码冲突时以代码为准，并顺手修正文档。

## 技术栈快照

| 维度 | 取值 |
| --- | --- |
| JDK / Gradle | `JDK 21+`（字节码要求）；Gradle 使用仓库 wrapper 锁定 |
| 依赖版本唯一来源 | [`gradle/libs.versions.toml`](gradle/libs.versions.toml)（Miuix `0.9.5-rc06` 处于 rc 阶段，**版本锁死**） |
| Android | 应用 ID `com.fmyron.exifbox`，`minSdk 26 / targetSdk 37`（详细配置见 [`androidApp/build.gradle.kts`](androidApp/build.gradle.kts)） |
| iOS | Bundle `com.fmyron.exifbox`，部署目标 `16.0`，Swift `5.9`，扩展 `com.fmyron.exifbox.ShareExtension`，App Group `group.com.fmyron.exifbox` |
| UI 引擎 | Miuix `0.9.5-rc06`（默认）+ COUI `2.2.0`（ColorOS 17 风格）；页面只用 `ui/theme/App*` 组件，双引擎约定见 [`docs/CONVENTIONS.md`](docs/CONVENTIONS.md) §5 |

## 文档导航

| 文档 | 什么时候读 |
| --- | --- |
| [`docs/PROGRESS.md`](docs/PROGRESS.md) | **所有改动前必看**：现状、半成品边界与下一步待办的唯一事实源 |
| [`docs/PROJECT.md`](docs/PROJECT.md) | 要改产品行为 / 架构前：功能规格、分层与数据流、数据模型、平台能力矩阵 |
| [`docs/CONVENTIONS.md`](docs/CONVENTIONS.md) | 新增文件 / 改 UI（Miuix、`TopAppBar`、`SmallTitle`、edge-to-edge）/ 写测试 / 提交前必读 |
| [`docs/WORKFLOW.md`](docs/WORKFLOW.md) | 构建、跑测试、iOS 出包、按改动类型做验证、排障、升级依赖 |
| [`docs/LEARNINGS.md`](docs/LEARNINGS.md) | 遇到平台怪问题先查：Miuix/AGP、PhotoKit、MediaStore、HEIC、HDR/ICC、坐标系等踩坑结论 |

## 仓库地图

```text
androidApp/                     Android 入口：权限、系统选择器宿主、ACTION_SEND 接收、挂载共享 UI
composeApp/src/commonMain/      共享领域模型、Miuix UI、导航、时间/坐标/文件名/格式与保存编排
composeApp/src/androidMain/     MediaStore 相册、ExifInterface 读写、Coil 缩略图
composeApp/src/iosMain/         PhotoKit + ImageIO 读写、PHPicker、分享导入桥
composeApp/src/commonTest/      纯逻辑单元测试（时间解析 / 坐标 / 文件名 / 保存计划 / 状态 / 选择器默认配置）
iosApp/                         SwiftUI 宿主 + 轻量 ShareExtension + XcodeGen 配置
docs/                           专题文档（见上表）
```

关键文件（改协议或核心行为时先读）：

- [`PlatformExifRepository.kt`](composeApp/src/commonMain/kotlin/com/fmyron/exifbox/domain/PlatformExifRepository.kt)——全部领域模型与平台接口契约，**改协议先改这里**。
- [`ImageFormatCatalog.kt`](composeApp/src/commonMain/kotlin/com/fmyron/exifbox/domain/usecase/ImageFormatCatalog.kt)——格式判定与红线唯一来源（RAW / HEIC / 可原地写格式）。
- [`SavePlanner.kt`](composeApp/src/commonMain/kotlin/com/fmyron/exifbox/domain/usecase/SavePlanner.kt)——逐张组装保存计划与部分失败重试冻结（可单测）。
- [`ExifEditorApp.kt`](composeApp/src/commonMain/kotlin/com/fmyron/exifbox/app/ExifEditorApp.kt)——主题、`miuix-nav` 路由与弹窗绑定。
- [`ExifEditorController.kt`](composeApp/src/commonMain/kotlin/com/fmyron/exifbox/app/ExifEditorController.kt)——工作台状态持有、加载/保存/回滚编排与并发守卫。
- [`HomeScreen.kt`](composeApp/src/commonMain/kotlin/com/fmyron/exifbox/ui/home/HomeScreen.kt)——ExifBox 首页与选图入口。
- [`PhotoEditorScreen.kt`](composeApp/src/commonMain/kotlin/com/fmyron/exifbox/ui/workbench/PhotoEditorScreen.kt)——照片编辑二级页（返回/撤销/恢复/保存）。
- [`WorkbenchState.kt`](composeApp/src/commonMain/kotlin/com/fmyron/exifbox/ui/workbench/WorkbenchState.kt)——编辑状态机、撤销/重做栈、前置校验与展示逻辑（可单测）。
- [`AndroidExifRepository.kt`](composeApp/src/androidMain/kotlin/com/fmyron/exifbox/platform/AndroidExifRepository.kt)——Android 写回、权限、格式红线。
- [`IosExifRepository.kt`](composeApp/src/iosMain/kotlin/com/fmyron/exifbox/platform/IosExifRepository.kt)——iOS 双写回路径（PhotoKit 快速路径 / ImageIO 容器路径）。
- [`MainActivity.kt`](androidApp/src/main/kotlin/com/fmyron/exifbox/MainActivity.kt)——权限 launcher、IntentSender、分享意图、系统照片选择器与设置持久化。

## 常用命令

```bash
# Windows 用 gradlew.bat，其余平台用 ./gradlew
./gradlew :composeApp:testAndroidHostTest --console=plain   # 共享逻辑单测
./gradlew :androidApp:assembleDebug --console=plain        # Debug APK
```

- APK 产物：`androidApp/build/outputs/apk/debug/androidApp-debug.apk`。
- 需要 JDK 21（`JAVA_HOME` 指向 21）：Compose/Miuix 1.13 的字节码是 JVM 21，低于 21 会在测试启动时报 `UnsupportedClassVersionError`。
- **iOS 边界**：工程在 [`gradle.properties`](gradle.properties) 启用了 `kotlin.native.ignoreDisabledTargets=true`，非 macOS 主机自动跳过 Apple target，无法编译或验证 `iosMain`；修改涉及跨端接口或 `iosMain` 时须明确说明 iOS 未编译验证，完整 iOS 构建见 [`docs/WORKFLOW.md`](docs/WORKFLOW.md)。

## 铁律（违反即返工）

1. **像素零重编码**：写元数据一律走容器级 API（Android `ExifInterface`、iOS `CGImageDestinationCopyImageSource`）。禁止 `BitmapFactory` / `UIImage` 解码再压缩——会丢 HDR 增益图与 ICC Profile，文件体积还会暴涨。
2. **隐私清理必须救回方向与色彩**：任何隐私清理（含 `ALL_METADATA`）执行后都要保留 `Orientation`、`ColorSpace`（ICC）与宽高类 Tag。两端已实现「先备份、后恢复」，改这块要保持。
3. **格式红线**：RAW 全平台只读；Android `ExifInterface` 写不了 HEIC（另存目前也不可用，见 `PROGRESS.md`）；Motion Photo 禁止原地 `ALL_METADATA` 清理。
4. **GPS 一律以 WGS-84 落盘**：GCJ-02 只在展示层转换（`CoordTransform`），回写前必须逆变换；中国大陆以外坐标直接透传。
5. **能力不足就降级**：Android 默认走应用内置选择器（自建 `MediaStore` 相册，支持直接修改原图；设置页可切 SAF 系统文件选择器或系统照片选择器）；系统照片选择器返回只读 `picker` URI（仅支持存为新图，属设计预期而非 bug）；只读 URI / 无 `assetIdentifier` / 权限被永久拒绝 / iOS 改「非时间定位」字段 → 置灰「修改原图」或给出「去系统设置」入口，改走 `SaveMode.SAVE_AS_NEW` 并说明原因，不要静默失败。
6. **写失败要可解释**：写回路径返回 `SaveResult`（`errorCode` + 按界面语言本地化的 `errorMessage`/`warningMessage`），不把业务异常抛进 UI 导致闪退；能力不足/读不到（例如定位被系统脱敏）要提示原因，不能静默当成「没有」。
7. **不擅自升级/新增依赖**：Miuix（0.9.5-rc06）、COUI（2.2.0）、Compose Material3（1.13.0）与 `material-color-utilities`（6.1.0）均**锁版本**，升级必须双端真机回归；新依赖先确认必要性，版本只登记在 `libs.versions.toml`（`coui-blur` 的 AAR minSdk 33，靠 `tools:overrideLibrary` + `isCouiMaterialSupported()` 守卫）。
8. **改完必验**：`testAndroidHostTest` + `assembleDebug` 至少跑通；涉及写回、权限、格式的改动必须在真机走一遍对应清单。
9. **文档同步**：完成/放弃的工作更新 [`docs/PROGRESS.md`](docs/PROGRESS.md)；可复用的平台结论写进 [`docs/LEARNINGS.md`](docs/LEARNINGS.md)；不要另起散落 md。

## 修改流程

1. 先查 [`docs/PROGRESS.md`](docs/PROGRESS.md)，确认现状、半成品边界与待办（`PROGRESS.md` 为状态唯一事实源）。
2. 按改动按需补读：改产品行为/跨端接口先看 `PROJECT.md`；新增文件、改 UI 或提交前必看 `CONVENTIONS.md`；遇平台或构建问题查 `LEARNINGS.md` / `WORKFLOW.md`。
3. 能放 `commonMain` 的逻辑不要下沉到 `androidMain` / `iosMain`；新增平台能力先改 common 接口，两端同时实现。
4. 纯逻辑补 `commonTest`；需要真机的项写进 `WORKFLOW.md` 的验证清单，不用 mock 冒充验收。
5. 跑命令 → 真机验证 → 更新 `PROGRESS.md`（必要时 `LEARNINGS.md`）。
6. 提交：`<type>: <祈使句描述>`，如 `fix: 修复批量时间保存后相册排序未刷新`。
