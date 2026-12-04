# AGENTS.md

面向前来改这个仓库的 AI 编码代理（以及新加入的开发者）的入口指引。
**动手前先读完本文件**；需要细节时按下表打开 `docs/` 里的专题文档。文档与代码冲突时以代码为准，并顺手修正文档。

## 一句话

`photo-exif-editor` 是 Android / iOS 的**本地照片时间与 EXIF 元数据编辑器**：Kotlin Multiplatform + Compose Multiplatform + Miuix 单代码库，可改拍摄时间、时区、定位、原始 Tag，做分项隐私清理，支持原地写回与另存新图。**所有读写都在设备本地完成，不上传任何照片。**

## 技术栈快照

| 维度 | 取值 |
| --- | --- |
| Kotlin / AGP / Gradle / JDK | `2.5.0` / `9.5.3` / `9.9.3`（wrapper 锁定）/ `21+` |
| Compose Multiplatform | `1.13.0` |
| UI | Miuix `0.9.5-rc04`（实验阶段，**版本锁死**） |
| Android | 应用 ID `com.app.exif.editor`，minSdk 26 / targetSdk 37 / compileSdk 37.2 / buildTools 37.0.0 |
| iOS | Bundle `com.app.exif.editor`，部署目标 16.0，Swift 5.9，扩展 `com.app.exif.editor.ShareExtension`，App Group `group.com.app.exif.editor` |
| 依赖版本唯一来源 | [`gradle/libs.versions.toml`](gradle/libs.versions.toml) |

## 文档导航

| 文档 | 什么时候读 |
| --- | --- |
| [`docs/PROJECT.md`](docs/PROJECT.md) | 要改产品行为/架构前：功能规格、分层与数据流、数据模型、平台能力矩阵、里程碑范围 |
| [`docs/CONVENTIONS.md`](docs/CONVENTIONS.md) | 写代码/UI/测试/提交前：命名、状态管理、Miuix 用法、平台层规矩、commit 格式 |
| [`docs/WORKFLOW.md`](docs/WORKFLOW.md) | 构建、跑测试、iOS 出包、按改动类型做验证、排障、升级依赖 |
| [`docs/PROGRESS.md`](docs/PROGRESS.md) | **动手前必看**：哪些已做、哪些只是半成品、下一步优先级——避免重复实现或把未交付当已交付 |
| [`docs/LEARNINGS.md`](docs/LEARNINGS.md) | 遇到平台怪问题先查：Miuix/AGP、PhotoKit、MediaStore、HEIC、HDR/ICC、坐标系等踩坑结论 |

## 仓库地图

```text
androidApp/                     Android 入口：权限、ACTION_SEND 接收、挂载共享 UI
composeApp/src/commonMain/      共享领域模型、Miuix UI、导航、时间/坐标/文件名工具
composeApp/src/androidMain/     MediaStore 相册、ExifInterface 读写、Coil 缩略图
composeApp/src/iosMain/         PhotoKit + ImageIO 读写、PHPicker、分享导入桥
composeApp/src/commonTest/      纯逻辑单元测试（时间解析 / 坐标 / 文件名 / 状态）
iosApp/                         SwiftUI 宿主 + 轻量 ShareExtension + XcodeGen 配置
docs/                           专题文档（见上表）
```

关键文件（改协议或核心行为时先读）：

- [`PlatformExifRepository.kt`](composeApp/src/commonMain/kotlin/com/app/exif/domain/PlatformExifRepository.kt)——全部领域模型与平台接口契约，**改协议先改这里**。
- [`ExifEditorApp.kt`](composeApp/src/commonMain/kotlin/com/app/exif/app/ExifEditorApp.kt)——主题、`miuix-nav` 路由、保存/撤销编排。
- [`WorkbenchState.kt`](composeApp/src/commonMain/kotlin/com/app/exif/ui/workbench/WorkbenchState.kt)——单页工作台状态机与展示逻辑（可单测）。
- [`AndroidExifRepository.kt`](composeApp/src/androidMain/kotlin/com/app/exif/platform/AndroidExifRepository.kt)——Android 写回、权限、格式红线。
- [`IosExifRepository.kt`](composeApp/src/iosMain/kotlin/com/app/exif/platform/IosExifRepository.kt)——iOS 双写回路径（PhotoKit 快速路径 / ImageIO 容器路径）。
- [`MainActivity.kt`](androidApp/src/main/kotlin/com/app/exif/MainActivity.kt)——权限 launcher、IntentSender、分享意图。

## 常用命令

```bash
# Windows 用 gradlew.bat，其余平台用 ./gradlew
./gradlew :composeApp:testAndroidHostTest --console=plain   # 共享逻辑单测
./gradlew :androidApp:assembleDebug --console=plain        # Debug APK
```

APK 产物：`androidApp/build/outputs/apk/debug/androidApp-debug.apk`。
需要 JDK 21（`JAVA_HOME` 指向 21）：Compose/Miuix 1.13 的字节码是 JVM 21，低于 21 会在测试启动时报 `UnsupportedClassVersionError`。
iOS 只能在 macOS + Xcode 上构建，步骤见 [`docs/WORKFLOW.md`](docs/WORKFLOW.md)。

## 铁律（违反即返工）

1. **像素零重编码**：写元数据一律走容器级 API（Android `ExifInterface`、iOS `CGImageDestinationCopyImageSource`）。禁止 `BitmapFactory` / `UIImage` 解码再压缩——会丢 HDR 增益图与 ICC Profile，文件体积还会暴涨。
2. **隐私清理必须救回方向与色彩**：任何 `PrivacyCleanPreset`（含 `ALL_METADATA`）执行后都要保留 `Orientation`、`ColorSpace`（ICC）与宽高类 Tag。两端已实现「先备份、后恢复」，改这块要保持。
3. **格式红线**：RAW 全平台只读；Android `ExifInterface` 写不了 HEIC（另存目前也不可用，见 PROGRESS）；Motion Photo 禁止原地 `ALL_METADATA` 清理。
4. **GPS 一律以 WGS-84 落盘**：GCJ-02 只在展示层转换（`CoordTransform`），回写前必须逆变换；中国大陆以外坐标直接透传。
5. **能力不足就降级**：只读 URI / 无 `assetIdentifier` / iOS 改「非时间定位」字段 → 置灰「修改原图」，改走 `SaveMode.SAVE_AS_NEW`，并说明原因；不要静默失败。
6. **写失败要可解释**：写回路径返回 `SaveResult`（`errorCode` + 中文 `errorMessage`），不把业务异常抛进 UI 导致闪退。
7. **不擅自升级/新增依赖**：Miuix 处于 rc 阶段，升级必须双端真机回归；新依赖先确认必要性，版本只登记在 `libs.versions.toml`。
8. **改完必验**：`testAndroidHostTest` + `assembleDebug` 至少跑通；涉及写回、权限、格式的改动必须在真机走一遍对应清单。
9. **文档同步**：完成/放弃的工作更新 [`docs/PROGRESS.md`](docs/PROGRESS.md)；可复用的平台结论写进 [`docs/LEARNINGS.md`](docs/LEARNINGS.md)；不要另起散落 md。

## 修改流程

1. 在 `PROGRESS.md` 确认这件事是否已做过、是否在计划内。
2. 在 `PROJECT.md` / `CONVENTIONS.md` 确认目标行为与写法。
3. 能放 `commonMain` 的逻辑不要下沉到 `androidMain` / `iosMain`；新增平台能力先改 common 接口，两端同时实现。
4. 纯逻辑补 `commonTest`；需要真机的项写进 `WORKFLOW.md` 的验证清单，不用 mock 冒充验收。
5. 跑命令 → 真机验证 → 更新 `PROGRESS.md`（必要时 `LEARNINGS.md`）。
6. 提交：`<type>: <祈使句描述>`，如 `fix: 修复批量时间保存后相册排序未刷新`。

## 当前未完成（详情见 PROGRESS）

- 撤销修改的快照只在内存，重启即丢，尚无数据库持久化。
- 批量时间四种模式已接入（统一 / 偏移 / 递增 / 文件名），但缺逐张预览确认页，且尚未真机验证。
- 地图选点与 GCJ-02 转换未接入；批量后台保活未做；Android HEIC 只能查看（另存会明确报错）。
