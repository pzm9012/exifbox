# Photo EXIF Editor 开发文档

本文档记录 `photo-exif-editor` 当前的工程结构、工具链规范、双端原生实现细节、构建测试方式及后续迭代边界，配合 [PLAN.md](./PLAN.md) 使用。

---

## 1. 工具链与依赖版本

版本统一由 [gradle/libs.versions.toml](../gradle/libs.versions.toml) 管理：

| 组件 | 版本 | 说明 |
| :--- | :--- | :--- |
| Gradle Wrapper | `9.9.3` | 由 `gradle/wrapper/gradle-wrapper.properties` 锁定 |
| AGP | `9.5.3` | 共享库使用 `com.android.kotlin.multiplatform.library`，入口使用 `com.android.application` |
| Kotlin | `2.5.0` | KMP + Compose Compiler + Serialization |
| Compose Multiplatform | `1.13.0` | 显式声明 `runtime` / `foundation` / `ui` 依赖（不再使用已弃用的 `compose.*` 别名） |
| Miuix | `0.9.5-rc04` | 引入 `miuix-ui`、`miuix-preference`、`miuix-icons-symbol`、`miuix-squircle`、`miuix-nav` |
| Coil 3 | `3.6.3` | Android 相册网格与缩略图异步加载（`coil-compose`） |
| AndroidX ExifInterface | `1.4.1` | Android 容器级 EXIF 读写 |
| Android SDK | `compileSdk 37.2` / `buildTools 37.0.0` / `minSdk 26` / `targetSdk 37` | 满足 Compose 1.13.0 与 Miuix 0.9.5-rc04 要求 |

---

## 2. 工程模块结构

遵循 AGP 9.0+ KMP 规范，Android 应用入口与共享 KMP 库已拆分为两个 Gradle 模块：

```text
photo-exif-editor/
├── androidApp/                         # Android 应用入口模块 (com.android.application)
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml         # 权限声明 + MAIN/ACTION_SEND/ACTION_SEND_MULTIPLE
│       └── kotlin/com/app/exif/
│           └── MainActivity.kt         # 读写权限宿主、分享意图接收、挂载 ExifEditorApp
├── composeApp/                         # KMP 共享模块 (com.android.kotlin.multiplatform.library)
│   ├── build.gradle.kts
│   └── src/
│       ├── commonMain/kotlin/com/app/exif/
│       │   ├── app/ExifEditorApp.kt            # ThemeController + miuix-nav NavDisplay + WindowBottomSheet/Dialog
│       │   ├── domain/
│       │   │   ├── PlatformExifRepository.kt   # 领域模型、PlatformExifRepository、PlatformGallerySource
│       │   │   └── usecase/
│       │   │       ├── CoordTransform.kt       # WGS-84 <-> GCJ-02 坐标系转换
│       │   │       ├── ExifDateTimeUtils.kt    # 纯 Kotlin EXIF 日期解析、闰年校验与 Epoch 转换
│       │   │       └── FilenameTimeParser.kt   # 标准相机/截屏/微信时间戳提取
│       │   └── ui/
│       │       ├── components/PhotoThumbnail.kt # 跨平台缩略图 expect 声明
│       │       ├── picker/GalleryPickerScreen.kt# Android MediaStore Miuix 三列网格选图页
│       │       ├── workbench/                   # 方案三单页轻卡片工作台与状态模型
│       │       ├── sheets/EditorSheets.kt       # NumberPicker 滚轮时间、隐私清理、保存模式、坐标编辑弹窗
│       │       ├── rawtags/RawTagsScreen.kt     # 分组折叠、仅看已改过滤、diff 高亮、单条 Tag 编辑
│       │       └── history/HistoryScreen.kt     # 修改历史与批次撤销
│       ├── commonTest/kotlin/com/app/exif/      # 共享逻辑单元测试（11 个测试用例）
│       ├── androidMain/kotlin/com/app/exif/
│       │   ├── picker/AndroidMediaStoreGallerySource.kt
│       │   ├── platform/AndroidExifRepository.kt
│       │   └── ui/components/PhotoThumbnail.android.kt
│       └── iosMain/kotlin/com/app/exif/
│           ├── MainViewController.kt
│           ├── picker/IosPhotoPicker.kt
│           ├── platform/IosExifRepository.kt
│           ├── share/IosSharedImportBridge.kt
│           └── ui/components/PhotoThumbnail.ios.kt
├── iosApp/                             # iOS SwiftUI 宿主与轻量分享扩展
│   ├── project.yml                     # XcodeGen 工程配置
│   ├── iosApp/                         # SwiftUI 宿主（App Group + exifedit:// URL Scheme）
│   └── ShareExtension/                 # 纯 Swift 分享扩展（不链接 ComposeApp）
└── docs/
    ├── PLAN.md                         # 完整产品与架构规划
    └── DEVELOPMENT.md                  # 本文档
```

---

## 3. 核心实现与平台边界说明

### 3.1 UI 导航与 Miuix 组件约束

- **路由导航**：使用 `miuix-nav` 的 `rememberNavBackStack<EditorRoute>(EditorRoute.Workbench)` 与 `NavDisplay`。`EditorRoute` 为 `@Serializable sealed interface`，包含 `Workbench`、`GalleryPicker`、`RawTags`、`History`。
- **弹窗层级**：所有底部抽屉与对话框统一使用 `WindowBottomSheet` / `WindowDialog` 并挂载于 `NavDisplay` 同级，且保持组件始终组合（通过 `show` 控制显隐以保留退出动画与系统返回拦截）。
- **图标与视觉**：使用 `MiuixIcons.Symbol.*` 配合 `rememberSymbolPainter` 渲染，`squircleClip` / `squircleBorder` 实现连续平滑圆角，所有时间、坐标、曝光与 Tag 数值均启用 `fontFeatureSettings = "tnum"` 等宽数字对齐。

### 3.2 Android 端原生实现

- **应用内选图（`AndroidMediaStoreGallerySource`）**：直接查询 `MediaStore.Images.Media.EXTERNAL_CONTENT_URI` 获取真实可写 URI，替代系统只读 Photo Picker，并同时申请 `READ_MEDIA_IMAGES`（API 33+）/ `READ_EXTERNAL_STORAGE`（API 26–32）与 `ACCESS_MEDIA_LOCATION`（API 29+）。
- **GPS 原值读取**：在 Android 10+ 上读取 `MediaStore` URI 时，持有 `ACCESS_MEDIA_LOCATION` 权限后会调用 `MediaStore.setRequireOriginal(uri)` 防止系统剥离 GPS 经纬度。
- **原地写回与权限**：
  - API 30+ 批量调用 `MediaStore.createWriteRequest()` 获取写入授权；API 29 捕获 `RecoverableSecurityException` 并弹窗重试。
  - 原地写入成功后同步更新 `MediaStore.DATE_TAKEN`、`DATE_MODIFIED` 及可写文件路径的 `File.setLastModified`。
- **安全保护红线与格式限制**：
  - 任何隐私清理均提前备份并在写回后恢复 `TAG_ORIENTATION` 与 `TAG_COLOR_SPACE`。
  - RAW（DNG/ARW/CR2/CR3/NEF/RAF/ORF/RW2）锁定只读，禁止原地与另存写入。
  - Motion Photo（检测 XMP `MotionPhoto`/`MicroVideo`）禁止原地执行 `ALL_METADATA` 全清理，提示改用“存为新图”。
  - Android `ExifInterface` 暂不支持写入 HEIC 容器，已标为不可原地修改，并在另存失败时返回明确格式说明。

### 3.3 iOS 端原生实现

- **选图与缩略图**：`IosPhotoPicker` 通过 `PHPickerViewController`（绑定 `PHPhotoLibrary.sharedPhotoLibrary()`）获取 `assetIdentifier` 与 `PHAssetResource` 元信息；缩略图通过 `PHImageManager` 异步请求并经 Skia 转 `ImageBitmap`。
- **双写回路径（`IosExifRepository`）**：
  - **快速路径**：仅修改拍摄时间与定位时，使用 `PHAssetChangeRequest.creationDate` / `.location` 原地无损更新，完整保留 Live Photo 与 iCloud 状态。
  - **容器路径**：修改任意 EXIF 或隐私清理时，通过 `CGImageSource` + `CGImageDestinationCopyImageSource` 零重编码拷贝像素流并创建新资产（`PHAssetCreationRequest`）。执行 `ALL_METADATA` 全清理时显式拷贝保留 `tiff:Orientation`，并在 `TIME_ONLY`/`ALL_METADATA` 下不再回填原 `phAsset.creationDate`。
- **Share Extension 中转**：`ShareViewController.swift` 仅在独立扩展进程将图片拷贝至 App Group（`group.com.app.exif.editor`）的 `SharedImports` 目录，通过 `exifedit://import?files=...` 拉起主 App，由 `IosSharedImportBridge` 解析导入（标记 `canModifyOriginal = false`，仅支持存为新图）。

---

## 4. 构建与测试

### 4.1 Android 单元测试与构建（Linux / macOS / Windows）

```bash
# 运行共享模块单元测试（CoordTransform / ExifDateTimeUtils / FilenameTimeParser / WorkbenchState）
./gradlew :composeApp:testAndroidHostTest --console=plain

# 构建 Android Debug APK（输出至 androidApp/build/outputs/apk/debug/androidApp-debug.apk）
./gradlew :androidApp:assembleDebug --console=plain
```

### 4.2 iOS 工程生成与编译（仅 macOS + Xcode）

`gradle.properties` 中启用了 `kotlin.native.ignoreDisabledTargets=true`，在 Linux 环境中会自动跳过 Apple Native 目标编译。在 macOS 上生成 Xcode 工程并编译：

```bash
cd iosApp
xcodegen generate
open PhotoExifEditor.xcodeproj
```

> 请确保 Xcode 中 `iosApp` 与 `ShareExtension` 的 Bundle ID、签名 Team 与 App Group（`group.com.app.exif.editor`）配置一致。

---

## 5. 当前进度与后续规划（P2 范围）

- **已完成（P0 + P1 / Milestone 1 基础闭环）**：
  - AGP 9.5 + KMP + Miuix `0.9.5-rc04` 可编译工程与 Android Debug APK 打包。
  - 双端选图、缩略图渲染、单页轻卡片工作台、滚轮时间/时区选择器、WGS-84 坐标弹窗编辑、原始 Tag 列表编辑与 diff 高亮、分项隐私清理与红线保护、原图/新图保存及内存批次撤销校验。
  - 11 项核心领域/状态单元测试。
- **待推进（P2 / Milestone 2–4）**：
  - Room KMP / SQLDelight 持久化 `edit_batches` 与 `edit_snapshots` 快照表（Before/After 对比与单张撤销）。
  - 批量工作台增强：相对时间偏移、按序递增 N 秒、多图文件名正则提取预览确认页、批量失败明细与一键重试 UI。
  - 位置卡迷你地图与全屏拖拽选点（接入 `CoordTransform` 进行 WGS-84 ↔ GCJ-02 校正）。
  - Android `BatchForegroundService` 后台保活与 iOS `UIApplication.beginBackgroundTask`。
