# LEARNINGS.md — 踩坑与平台约束

只记录**可复用**的结论：换个任务还会遇到、能省一次试错的才写。格式为「现象 → 原因 → 做法」，并附代码位置。
一次性调试过程、临时 TODO 不写这里（进度写 [`PROGRESS.md`](./PROGRESS.md)）。

## A. 构建与工具链

**A1. Miuix 处于 rc 阶段，API 会变**
现象：升级 Miuix 后 `WindowBottomSheet` / `NavDisplay` / `NumberPicker` 可能编译不过或行为变化。
原因：`0.9.5-rc04` 仍是预览版。
做法：版本锁死在 `libs.versions.toml`；升级单独提交，逐屏回归（工作台/三个 sheet/历史/选图）。见 `composeApp/build.gradle.kts`。

**A2. AGP 9 的 KMP 工程必须拆「入口」与「共享库」**
现象：共享模块用 `com.android.application` 会与 KMP 冲突；反过来入口也拿不到 APK。
原因：AGP 9 推荐 `com.android.kotlin.multiplatform.library` 承载 KMP，应用入口单独建 `com.android.application` 模块。
做法：`composeApp` 用 KMP 库插件（namespace `com.fmyron.exifbox.shared`、`withHostTest {}`），`androidApp` 用应用插件并依赖 `projects.composeApp`。host 单测任务因此是 `:composeApp:testAndroidHostTest`。

**A3. Linux / Windows 上不能编 Apple target**
现象：非 macOS 机器直接构建会因缺 Xcode 工具链失败。
原因：Kotlin/Native 需要 macOS SDK 才能链接 iOS 产物。
做法：`gradle.properties` 里 `kotlin.native.ignoreDisabledTargets=true` 自动跳过；iOS 验证必须换 macOS。不要为此在 `iosMain` 写「假实现」骗过编译。

**A4. Xcode 工程由 XcodeGen 生成**
现象：手改 `.xcodeproj` 后执行 `xcodegen generate`，改动全部丢失。
原因：`iosApp/project.yml` 是唯一事实源。
做法：改 target、build settings、依赖都改 `project.yml`；生成物不入库。

**A5. Xcode 构建依赖 Gradle 产出 framework**
现象：Xcode 报找不到 `ComposeApp`。
原因：宿主工程通过 preBuild 脚本跑 `:composeApp:embedAndSignAppleFrameworkForXcode`，并把 `FRAMEWORK_SEARCH_PATHS` 指向 `composeApp/build/xcode-frameworks/...`。
做法：先确认该 Gradle 任务能跑通，再检查 search path 与签名。见 `iosApp/project.yml`。

**A6. Compose / Miuix 1.13 的产物是 JVM 21 字节码**
现象：`Cannot inline bytecode built with JVM target 21 into bytecode that is being built with JVM target 17`；把目标改到 21 后，单测又报 `UnsupportedClassVersionError: class file version 65.0`。
原因：Compose Multiplatform 1.13 / Miuix 0.9.5 的产物以 JVM 21 编译；工程默认目标 17，测试 JVM 也跑在 17。
做法：`composeApp` 设 `compilerOptions.jvmTarget = JVM_21`，`androidApp` 的 `compileOptions` 用 21，并用 JDK 21 运行 Gradle（`JAVA_HOME`）。见 `composeApp/build.gradle.kts` 与 `androidApp/build.gradle.kts`。

**A7. 未指定 NoActionBar 主题会出现「双层标题栏」**
现象：Compose/Miuix 页面顶部同时出现系统 ActionBar 和自绘标题，两层都不符合设计。
原因：应用没有声明 `android:theme`，平台默认 `Theme.DeviceDefault` 自带 ActionBar。
做法：在 `AndroidManifest.xml` 的 application 上指定继承 `android:Theme.Material.NoActionBar` 的主题（夜间用 `values-night`），页面里只用 Miuix `TopAppBar` 绘制标题；不要用 `SmallTopAppBar` 混搭。

**A8. 非 macOS 上 Android Studio Sync 缺 cinterop 元数据索引**
现象：Windows 上 Sync 报 `FileNotFoundException`，指向 `.kotlin/metadata/kotlinTransformedCInteropMetadataLibraries/.composeApp-appleMain.cinteropLibraries.json`。
原因：Apple target 在非 macOS 上被 `kotlin.native.ignoreDisabledTargets=true` 跳过，IDE 解析时仍会读取该索引；而生成索引的 transform 任务不一定在 Sync 前执行。
做法：在 `composeApp/build.gradle.kts` 的非 macOS 分支里于 `afterEvaluate` 补空占位（`[]`）。注意此时 `kotlin.sourceSets` 仍是空的（source set 要到任务创建阶段才填充），所以不能遍历 `sourceSets`，要按 `appleMain/appleTest/iosMain/iosTest/nativeMain/nativeTest` 显式列出；macOS 上不写占位，保留 transform 生成的真实内容。

**A9. edge-to-edge 后手势提示线会压住底部内容**
现象：`enableEdgeToEdge()` + 透明导航栏后，底部按钮或列表最后一项被手势提示线遮挡。
原因：Compose 不会自动避让系统栏；`Scaffold` 的 `paddingValues` 只包含 topBar/bottomBar，不包含系统栏 insets。
做法：底部操作栏加 `Modifier.navigationBarsPadding()`；没有 bottomBar 的列表也要加（或把 `WindowInsets.navigationBars` 并入 contentPadding）。顶部交给 Miuix `TopAppBar` 的默认 insets，避免双重留白。

**A10. Android 系统照片选择器返回只读 URI**
现象：从系统照片选择器进入后「修改原图」被禁用，保存只能另存新图。
原因：URI 形如 `content://media/picker/...`，应用没有写权限；`isWritableMediaStoreUri` 判定为只读。
做法：保持 `canModifyOriginal=false`，在保存方式里自动落到「存为新图」；需要原地修改时提示用户切到「应用内相册」（设置 → 照片选择器）。另外系统选择器可能剥离 GPS，需要位置编辑时应引导使用应用内相册。

**A11. 改 Bundle ID 时必须同步 URL Scheme**
现象：App 改包名后新旧版本可共存，但分享扩展通过旧 Scheme 拉起主 App 时可能命中旧版本，导致导入无反应。
做法：Bundle ID / App Group / URL Scheme 一起改（如 `exifbox://import`），并同步 Share Extension、Kotlin 桥接与文档；改完在装有旧版本的设备上验证。

**A12. Photo Picker 的 DISPLAY_NAME 可能是数字 ID**
现象：Android 13+ 系统照片选择器返回的 URI 用 `OpenableColumns.DISPLAY_NAME` 查询，有时拿到的是数字 ID，界面只剩「10000」这类名称。
做法：优先把 picker URI 转成 `MediaStore.getMediaUri` 的底层 URI，再依次查 `PickerMediaColumns.DISPLAY_NAME`、`PickerMediaColumns.DATA`、`OpenableColumns.DISPLAY_NAME`；按 basename 拒绝纯数字短名称，最后兜底 `照片.<ext>`。不要用 URI 的 `lastPathSegment` 当文件名。SAF 文件选择器仍用 `OpenableColumns`。

## B. 写回与元数据保真

**B1. 任何「解码再编码」都会毁掉照片**
现象：另存后文件体积暴涨、HDR 照片发灰、Display P3 变 sRGB。
原因：`BitmapFactory` / `UIImage` 解码重压缩会丢 ICC Profile 与 HDR 增益图，且重新压缩像素。
做法：全程字节拷贝 + 容器级元数据改写。Android 用 `ExifInterface`（见 `AndroidExifRepository.saveAsNewCopy`），iOS 用 `CGImageSource` + `CGImageDestinationCopyImageSource`（见 `IosExifRepository.rewriteMetadataLosslessly`）。

**B2. 全量清理会顺手删掉方向与色彩标签**
现象：勾选「清理全部元数据」后，竖拍照片变横、P3 照片发灰。
原因：`Orientation`、`ColorSpace` 也在可清理 Tag 列表里。
做法：写入前备份 `Orientation` / `ColorSpace`，写完强制恢复；iOS 全清时用 `kCGImageDestinationMergeMetadata = false` 并显式 `tiff:Orientation`。两端均已实现，改动这块必须保留。

**B3. Android `ExifInterface` 写不了 HEIC**
现象：HEIC 原地写报错；另存改元数据同样写不进去。
原因：HEIC 是 ISOBMFF 容器，AndroidX `ExifInterface` 只支持 JPEG/PNG/WebP 等容器。
做法：原地与另存入口都直接返回 `ANDROID_HEIC_WRITE_UNSUPPORTED`，不再尝试必然失败的写入；真正支持需引入 Exiv2/Rust 之类的容器级库。当前状态见 [`PROGRESS.md`](./PROGRESS.md) 缺口 2。

**B4. Motion Photo 是「JPEG + 尾部 MP4」**
现象：原地清理全部元数据后，动态照片的视频段丢失或播放异常。
原因：JPEG 尾部拼接了 MP4 流，见 `XMP` 中的 `GCamera:MotionPhoto` / `MicroVideo`。
做法：读取时检测 XMP 标记；原地 `ALL_METADATA` 直接拦截，提示改用「存为新图」或分项清理。见 `AndroidExifRepository.modifyOriginalInPlace`。

**B5. iOS 不允许应用直接改相册原文件字节流**
现象：想「原地改 EXIF」在 iOS 上无从下手；`PHAssetChangeRequest` 只能改时间与定位。
原因：PhotoKit 的资产模型不暴露可写的原始文件。
做法：仅时间/定位走 `PHAssetChangeRequest.creationDate` / `.location`（保留 Live Photo 与 iCloud）；其他字段只能 `CGImageDestinationCopyImageSource` 另存为相册新资产（`PHAssetCreationRequest`）。

**B6. 原地写必须用可写文件描述符**
现象：用 `openInputStream` 构造的 `ExifInterface` 调 `saveAttributes()` 不生效或抛错。
原因：`ExifInterface` 写回需要可写 file descriptor / 可写文件。
做法：Android 用 `contentResolver.openFileDescriptor(uri, "rw")` + `ExifInterface(pfd.fileDescriptor)`；另存则在临时文件上用 `ExifInterface(File)`。

**B7. ImageIO 合并元数据的开关决定「清理」是否生效**
现象：传了 `kCGImageDestinationMetadata` 但被清理的标签又回来了。
原因：`kCGImageDestinationMergeMetadata = true` 会把源文件元数据合并进来，覆盖你的删除。
做法：全清场景置 `false`；局部修改保持 `true` 以保留未改动的标签。见 `IosExifRepository.rewriteMetadataLosslessly`。

## C. Android 权限与存储

**C1. 分区存储写原图有两套授权机制**
现象：直接写 `MediaStore` URI 抛 `SecurityException`。
原因：API 30+ 要用户通过系统弹窗批量授权；API 29 只能针对单张走 `RecoverableSecurityException`。
做法：API 30+ 先 `MediaStore.createWriteRequest(uris)` 拿 `PendingIntent`，由 `MainActivity` 的 `StartIntentSenderForResult` 拉起；API 29 捕获 `RecoverableSecurityException` 后用其 `userAction.actionIntent` 重试。见 `AndroidExifRepository.requestWritePermission` / `modifyOriginalInPlace`。

**C2. 读 GPS 会被系统「打码」**
现象：能读到 EXIF，但经纬度是空的。
原因：Android 10+ 查询 `MediaStore` 时默认剥离位置信息，除非持有 `ACCESS_MEDIA_LOCATION` 并用 `MediaStore.setRequireOriginal(uri)`。
做法：读取前调用 `resolveOriginalReadUri`；权限申请里带上 `ACCESS_MEDIA_LOCATION`（已在 `AndroidMediaStoreGallerySource.requestReadPermission`）。

**C3. 另存新图要「先挂起、写完再发布」**
现象：写入中途被杀，相册里留下半张损坏图或空记录。
原因：没走 `IS_PENDING` 协议。
做法：`insert` 时 `IS_PENDING=1` → 写流 → `update(IS_PENDING=0)`；异常时删除占位记录（`saveAsNewCopy` 的 `catch` 已处理）。

**C4. 不是所有 `content://` 都能原地写**
现象：从系统 Photo Picker / 第三方 App 分享进来的图片，原地写失败。
原因：`picker` / `picker_get_content` 段是只读代理；第三方分享 URI 也没有 `MediaStore` 写权限。
做法：用 `isWritableMediaStoreUri`（authority + 首段判断）计算 `canModifyOriginal`；不可写时 UI 置灰「修改原图」并默认另存。

**C5. 文件系统创建时间改不了**
现象：用户要求「把照片创建时间改到某天」，改完系统仍显示旧日期。
原因：非 Root 下 inode 的 `birthtime`/`ctime` 没有修改 API；系统相册看的是 EXIF + `DATE_TAKEN`。
做法：改 EXIF 时间 + `MediaStore.DATE_TAKEN` + 文件 `lastModified`（`syncMediaStoreTimestamps`），并在 UI 上明确区分「拍摄时间 / 相册显示时间 / 文件修改时间」。

**C6. `MediaStore.update` 与 `setLastModified` 是尽力而为**
现象：EXIF 已改成功，但相册排序没变。
原因：`update` 可能被系统忽略，`DATA` 路径查询在部分设备上返回空。
做法：这两步包 `runCatching`，不当作写回成功判据；成功后重新 `readMetadata` 刷新界面，让用户看到真实结果。

## D. iOS 权限与相册

**D1. PHPicker 给的是 `assetIdentifier`，不是文件**
现象：拿到的不是文件路径，无法直接读字节。
原因：`PHPickerViewController` 默认只返回本地标识符。
做法：用 `PHAsset.fetchAssetsWithLocalIdentifiers` 换 `PHAsset`，再通过 `PHImageManager` 请求原图数据；没有 identifier 的来源（分享导入）走文件路径分支。见 `IosPhotoPicker` / `IosExifRepository.readMetadata`。

**D2. 开启「优化储存空间」后原图在云端**
现象：读元数据或另存时报错/超时。
原因：本地只有缩略图，需要从 iCloud 下载。
做法：`PHImageRequestOptions.networkAccessAllowed = true`，`deliveryMode = HighQualityFormat`，`version = Original`，用 `progressHandler` 上报进度，`invokeOnCancellation` 取消请求；失败文案提示检查网络。

**D3. Live Photo 是「照片 + 视频」两种资源**
现象：另存 Live Photo 后动态效果消失。
原因：只拷贝了静态图资源。
做法：用 `mediaSubtypes & PHAssetMediaSubtypePhotoLive` 判断；仅改时间/定位时保留原资产（快速路径），其他修改另存时明确提示只导出静态帧。

**D4. 分享扩展不能用 Compose，且受内存上限约束**
现象：扩展里启动 Compose/Skiko 直接被杀（约 120 MB 上限）。
原因：扩展进程资源受限。
做法：扩展只做纯 Swift 文件中转（拷到 App Group `SharedImports`），再用 URL Scheme 拉起主 App；`project.yml` 中扩展 target 不链接 `ComposeApp`，并设 `APPLICATION_EXTENSION_API_ONLY=YES`。

**D5. 同一个 URL 可能重复回调**
现象：从扩展返回主 App 后，同一批照片被加载两次。
原因：URL 回调与 `LaunchedEffect` 重入。
做法：`SharedImportEvent` 带自增 `eventId`，UI 用 `LaunchedEffect(sharedImportEvent?.eventId)` 去重；Android 分享意图同理（`shareEventCounter`）。

## E. 时间与坐标

**E1. GPS 必须以 WGS-84 落盘**
现象：接国内地图后，照片位置整体偏移几百米。
原因：高德/腾讯等底图用 GCJ-02，EXIF 标准要求 WGS-84。
做法：展示前 `WGS-84 → GCJ-02`，回写前逆变换，境外坐标直接透传；转换逻辑集中在 `domain/usecase/CoordTransform.kt`，并有单测。当前尚未接入 UI（见 PROGRESS）。

**E2. EXIF 时间没有时区**
现象：同一张照片在不同时区打开，显示时间差 8 小时。
原因：`DateTimeOriginal` 是本地墙钟时间，时区信息在 `OffsetTimeOriginal`。
做法：解析/格式化统一走 `ExifDateTimeUtils`，用偏移换算 epoch；写入时默认同步三个时间字段与时区（`syncAllTimeFields`）。UI 端日/月选择必须跨月 clamp（`NumberPicker` 已按 `daysInMonth` 限制）。

**E3. 文件名时间规则要防「假匹配」**
现象：`vacation_cover.jpg` 被解析出时间；`IMG_20230229_120000.jpg` 被当成合法日期。
原因：正则过于宽松 / 未校验日历。
做法：`FilenameTimeParser` 只接受已知模式（`IMG_yyyyMMdd_HHmmss`、截屏、`mmexport`/`wx_camera` epoch），并校验月末与闰年；测试里已覆盖非法用例。

**E4. 相对时间偏移是墙钟算术，不要掺时区**
现象：实现「+1 天」时若先按 `OffsetTimeOriginal` 转绝对时刻再转回，结果会差几个小时，跨时区照片更乱。
原因：`DateTimeOriginal` 是本地墙钟时间，用户要的是同一面钟上的加减；时区只影响绝对时刻，不影响「晚 1 小时」这件事。
做法：`ExifDateTimeUtils.addSeconds` 按「civil 日期 → 天序号 → 秒 → 加偏移 → civil 日期」计算，不读时区；需要改时区时单独写 `OffsetTimeOriginal`。

## F. 测试与验证

**F1. 把展示逻辑放进 state，才能单测**
现象：UI 里拼字符串，没法测批量「多个值」等规则。
原因：Composable 内的逻辑不可直接断言。
做法：`WorkbenchUiState` 提供 `displayDateTime()` / `displayLocation()` / `displayCameraSummary()` 等纯函数，`commonTest` 直接断言（`WorkbenchStateTest`）。

**F2. 平台能力没有单测，只能真机**
现象：单测全绿，真机上写回仍失败。
原因：权限、`MediaStore`、`PhotoKit`、iCloud 都不可在 JVM 单测里模拟；模拟器的相册/权限行为也与真机不同。
做法：平台层改动按 [`WORKFLOW.md`](./WORKFLOW.md) 的真机清单验证；不要把 mock 通过当成验收。

**F3. 单测要覆盖边界而不是 happy path**
现象：闰年、月末、时区负偏移、坐标临界值在真机上才暴露。
原因：用例只写了常规输入。
做法：新增解析/转换逻辑时，至少补一条非法输入或边界输入（参考现有 `FilenameTimeParserTest.rejectsUnmatchedAndInvalidDateFilenames`）。
