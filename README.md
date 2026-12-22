# ExifBox

基于 **Kotlin Multiplatform (KMP) + Compose Multiplatform + [Miuix](https://github.com/compose-miuix-ui/miuix)** 的手机端本地照片时间与 EXIF 元数据管理工具，支持 Android 与 iOS。所有读写都在设备本地完成，不上传照片。

## 核心特性

- **双打开入口**：应用内照片选择器（Android 自建 `MediaStore` + Coil 3 相册网格 / iOS `PHPickerViewController`）+ 系统照片分享菜单（Android `ACTION_SEND` / iOS 轻量 Swift `Share Extension` + App Group 中转）。
- **双查看模式**：单页轻卡片可视化视图（含 Miuix `NumberPicker` 滚轮时间选择）+ 分组可折叠、可搜索、支持单条编辑与 diff 高亮的原始 EXIF/TIFF/GPS/XMP 数据列表。
- **批量整理工作台**：批量时间设置、文件名正则/微信时间戳提取、多选差异态检测。
- **分项隐私清理**：支持仅位置、仅时间、位置+设备、全部元数据清理，强制保留 `Orientation` 与色彩配置（ICC Profile）。
- **双保存模式与撤销修改**：支持无损原地修改原图与存为新图；修改原图时记录元数据快照，支持按批次撤销。

## 目录结构

- `androidApp/`：Android 应用入口模块（AGP 9.5 独立应用模块，包含 `MainActivity` 与 `AndroidManifest.xml`）
- `composeApp/src/commonMain`：共享领域模型、`miuix-nav` 导航、相册选图页、Miuix 单页工作台、`WindowBottomSheet`/`WindowDialog` 及工具类
- `composeApp/src/commonTest`：共享核心算法与状态单元测试
- `composeApp/src/androidMain`：`AndroidExifRepository`（`MediaStore` + `ExifInterface`）、`AndroidMediaStoreGallerySource` 与 Coil 3 缩略图实现
- `composeApp/src/iosMain`：`IosExifRepository`（`PhotoKit` + `ImageIO` 无损改写）、`IosPhotoPicker`、`IosSharedImportBridge` 与 `MainViewController`
- `iosApp/`：iOS SwiftUI 宿主工程（`iosApp/`）、轻量 Swift `ShareExtension/` 与 XcodeGen 配置（`project.yml`）
- `docs/`：产品、约定、流程、进度与经验文档

## 开发与构建

工具链版本见 [`gradle/libs.versions.toml`](gradle/libs.versions.toml) 与 [`gradle/wrapper/gradle-wrapper.properties`](gradle/wrapper/gradle-wrapper.properties)（Gradle 9.9.3、AGP 9.5.3、Kotlin 2.5.0、Compose Multiplatform 1.13.0、Miuix 0.9.5-rc06）。

```bash
./gradlew :composeApp:testAndroidHostTest --console=plain   # Android 单元测试
./gradlew :androidApp:assembleDebug --console=plain        # Debug APK
```

iOS 需在 macOS + Xcode 下用 `xcodegen generate`（基于 `iosApp/project.yml`）生成工程并构建；Linux/Windows 通过 `kotlin.native.ignoreDisabledTargets=true` 自动跳过 Apple Native 目标。完整流程与验证清单见 [`docs/WORKFLOW.md`](docs/WORKFLOW.md)。开发入口与规范索引见 [AGENTS.md](AGENTS.md)。

## To Do

- [x] Android 手机构建测试
- [ ] 时间修改可用性测试
- [ ] 平板 UI 适配测试
- [ ] iOS 构建测试

## 许可证

ExifBox 使用 [Apache License 2.0](LICENSE) 开源许可证。第三方依赖及资源遵循各自的许可证，详见 [第三方许可声明](THIRD_PARTY_NOTICES.md)。

Copyright © 2026 洺渊 (pzm9012)。
