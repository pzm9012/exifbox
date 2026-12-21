# LEARNINGS.md — 踩坑与平台约束

只记录**可复用**的结论：换个任务还会遇到、能省一次试错的才写。格式为「现象 → 原因 → 做法」，并附代码位置。
一次性调试过程、临时 TODO 不写这里（进度写 [`PROGRESS.md`](./PROGRESS.md)）。

## A. 构建与工具链

**A1. Miuix 处于 rc 阶段，API 会变**
现象：升级 Miuix 后 `WindowBottomSheet` / `NavDisplay` / `NumberPicker` 可能编译不过或行为变化。
原因：`0.9.5-rc06` 仍是预览版。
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

**A13. `miuix-blur` 的 minSdk 是 33，必须靠 `tools:overrideLibrary` 放行**
现象：加 `libs.miuix.blur` 后清单合并报错（库 minSdk 33 > 应用 minSdk 26）；加 `tools:overrideLibrary="top.yukonga.miuix.kmp.blur"` 后能编过。
原因：该 AAR 的 `AndroidManifest` 声明 `minSdkVersion=33`，而 `isRuntimeShaderSupported()` 实际就是 `Build.VERSION.SDK_INT >= 33`。
做法：模糊只在 `rememberTopBarBackdrop()`（判断 `isRuntimeShaderSupported()`）之后才调用，全站 8 个页面都走这一入口；**不要在别处直接调 `textureBlur` / `progressiveTextureBlur` / `rememberLayerBackdrop`**，overrideLibrary 让构建期不再拦 minSdk 冲突。API 26 / 31 真机需各回归一次（待验证）。

**A14. 非 macOS 主机的 `git fetch` / Gradle 可能因沙箱与 TLS 环境失败**
现象：`git fetch` 报 `ssh.exe: couldn't create signal pipe, Win32 error 5`；`gradlew` 报无法写 `~/.gradle/...zip.lck`；首次拉取 `miuix-blur` 时 `Could not resolve` 并伴随 TLS handshake 报错。
原因：MSYS 版 `ssh` 在受限令牌下建不了 signal pipe；Gradle 需要写用户级缓存；新依赖未命中缓存时要联网。
做法：`GIT_SSH` 指向原生 Windows OpenSSH（`C:\Windows\System32\OpenSSH\ssh.exe`）；Gradle 在 `~/.gradle` 需要写权限；依赖解析失败先重试一次，仍失败再清 `composeApp/build/kotlin` 并 `gradlew --stop`。这些是环境问题，不要改工程配置去绕。

**A15. Photo Picker 的 DISPLAY_NAME 可能是数字 ID**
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
现象：只清定位 / 只删某条 Tag 的补丁返回成功，回读发现标签还在。
原因：`kCGImageDestinationMergeMetadata = true` 时 ImageIO 只「加上/更新」你给的标签，**源文件里被删掉的标签会保留**（`CGImageDestinationCopyImageSource` 的 `kCGImageDestinationMetadata` 是「合并」，不是「替换」）；把标签从 `CGImageMetadata` 副本里 `RemoveTag` 对合并结果没有影响。
做法：
- 只清定位：保持 `merge = true`，并置 `kCGImageMetadataShouldExcludeGPS = true`——定向去掉 EXIF 与 XMP 里的 GPS，其余元数据原样保留。
- 清时间/设备/单条 Tag（`clearArtist` / `clearSoftware` / `rawTagRemovals`）：必须 `merge = false` + 用 `CGImageMetadataCreateMutableCopy` 的完整副本整体替换，否则删除不生效。
- 全清（`ALL_METADATA`）：`merge = false` + 空元数据 + 救回方向/色彩/宽高。
- 验收必须**回读导出文件**（ExifTool 或本应用重新读取），不能只看系统相册是否显示位置。见 `IosExifRepository` 的 `requiresMetadataReplacement` / `requiresGpsExclusion`。

**B8. androidx `ExifInterface` 的 STRING 标签只按 US-ASCII 读，中文会变 `??????`**
现象：中文作者名 / 描述 / XMP 在应用里显示成 `??????`。
原因：`getAttribute` 对 STRING 类型按 ASCII 解码；`setAttribute` 写时也按 ASCII 编码，非 ASCII 字符被替换。另外第三方 App 写入的编码并不统一：国产相机/修图 App 常用 GBK，部分 Windows 工具用 UTF-16（`UserComment` 还带 8 字节字符集头）。
做法：
- 读：走公开的 `getAttributeBytes`，按 `UTF-8 BOM → UTF-16 BOM → UTF-16 零字节分布 → 严格 UTF-8 → GB18030` 顺序探测（`AndroidExifRepository.decodeExifTextBytes`）；XMP 同一路径；`UserComment` 先剥 8 字节头再按 UTF-16BE/LE（按汉字命中率挑端序）解码（`decodeUserCommentBytes`）。
- 写：先 `setAttribute`，再用反射把 `mAttributes` 里对应条目替换成 UTF-8 字节的 `ExifAttribute`（`setUtf8Attribute`）。反射依赖 `androidx.exifinterface` 的私有字段名，release 混淆或升级版本前必须复核——`androidHostTest` 里的 `AndroidExifUtf8Test` 会在字段/构造器消失时先失败。
- `UserComment` 只读不写（`NON_ROUNDTRIP_TAGS`）：它带格式头，回写容易破坏原始字节，撤销快照里不参与恢复。

**B9. 重命名是「成功保存」里的隐性失败点**
现象：保存提示成功，但文件名没变。
原因：`MediaStore.DISPLAY_NAME` 更新、`DocumentsContract.renameDocument` 都可能静默失败/返回 null，原实现把异常吞掉后仍返回 `success = true`。
做法：重命名单独返回 `RenameOutcome(warning)`，写回成功后把原因塞进 `SaveResult.warningMessage`，由 `ExifEditorController` 汇总到状态栏与 Toast（见 `renameMediaToShootingTime`）。

## C. Android 权限与存储

**C1. 分区存储写原图有两套授权机制**
现象：直接写 `MediaStore` URI 抛 `SecurityException`；反过来，本应用自己入库的照片也会被无条件弹一次授权框。
原因：API 30+ 要用户通过系统弹窗批量授权；API 29 只能针对单张走 `RecoverableSecurityException`。但 `createWriteRequest` 是「请求」而非「检测」，已可写的照片也会走一遍弹窗流程。
做法：API 30+ 先对每个 MediaStore URI 探测可写描述符（`openFileDescriptor(uri, "rw")`）：全部可写就直接放行，只有确实写不了的才 `MediaStore.createWriteRequest(uris)` 并交给 `MainActivity` 拉起；API 29 捕获 `RecoverableSecurityException` 后用其 `userAction.actionIntent` 重试。见 `AndroidExifRepository.requestWritePermission` / `modifyOriginalInPlace`。

**C2. 读 GPS 会被系统「打码」**
现象：能读到 EXIF，但经纬度是空的。
原因：Android 10+ 查询 `MediaStore` 时默认剥离位置信息，除非持有 `ACCESS_MEDIA_LOCATION` 并用 `MediaStore.setRequireOriginal(uri)`。
做法：读取前调用 `resolveOriginalReadUri`；权限申请里带上 `ACCESS_MEDIA_LOCATION`（已在 `AndroidMediaStoreGallerySource.requestReadPermission`）。
注意：一旦没授权，`latitudeWgs84 == null` 只代表「读不到」，**不代表原图没有定位**。`PhotoMetadataBundle.locationReadable` 记录这个区别，撤销时按「读不到」处理（保持现状 + 提示），绝不能当成「本次新增」删掉。

**C3. 另存新图要「先挂起、写完再发布」**
现象：写入中途被杀，相册里留下半张损坏图或空记录。
原因：没走 `IS_PENDING` 协议。
做法：`insert` 时 `IS_PENDING=1` → 写流 → `update(IS_PENDING=0)`；异常时删除占位记录（`saveAsNewCopy` 的 `catch` 已处理）。

**C4. 不是所有 `content://` 都能原地写**
现象：从系统 Photo Picker / 第三方 App 分享进来的图片，原地写失败；部分 SAF 只读文档却显示「可修改原图」。
原因：`picker` / `picker_get_content` 段是只读代理；第三方分享 URI 也没有 `MediaStore` 写权限；SAF 文档的 URI 形状无法区分读写，必须查权限标志。
做法：用 `isWritableMediaStoreUri`（authority + 首段判断）计算 `canModifyOriginal`；SAF 文档再用 `safDocumentSupportsWrite()` 读 `DocumentsContract.Document.COLUMN_FLAGS` 的 `FLAG_SUPPORTS_WRITE`，不满足就置灰「修改原图」并默认另存。

**C5. 文件系统创建时间改不了**
现象：用户要求「把照片创建时间改到某天」，改完系统仍显示旧日期。
原因：非 Root 下 inode 的 `birthtime`/`ctime` 没有修改 API；系统相册看的是 EXIF + `DATE_TAKEN`。
做法：改 EXIF 时间 + `MediaStore.DATE_TAKEN` + 文件 `lastModified`（`syncMediaStoreTimestamps`），并在 UI 上明确区分「拍摄时间 / 相册显示时间 / 文件修改时间」。

**C6. `MediaStore.update` 与 `setLastModified` 是尽力而为**
现象：EXIF 已改成功，但相册排序没变。
原因：`update` 可能被系统忽略，`DATA` 路径查询在部分设备上返回空。
做法：这两步包 `runCatching`，不当作写回成功判据；成功后重新 `readMetadata` 刷新界面，让用户看到真实结果。

**C7. 相册分页：不要把 LIMIT/OFFSET 拼进 sortOrder**
现象：内置相册打开就报「相册读取失败：Invalid token LIMIT」（真机 HyperOS 复现）。
原因：`ContentResolver.query` 没有 offset 参数，之前把 `LIMIT n OFFSET m` 拼进 `sortOrder`；部分 MediaProvider 会校验排序串并直接抛 `SQLiteException("Invalid token LIMIT")`。
做法：`sortOrder` 只放真实排序字段（`DATE_TAKEN DESC, DATE_MODIFIED DESC, _ID DESC`），分页在游标上做：跳过 `offset` 行、只映射 `limit` 行后 `break`（跨进程游标按 CursorWindow 增量取窗，不会一次把全库读进内存）。每页 `PlatformGallerySource.DEFAULT_PAGE_SIZE`，返回条数小于页大小即到底；合并用 `GalleryPaging.append` 按 id 去重（并发插入/删除时 offset 漂移也不会产生重复 key）。文件夹筛选用 `BUCKET_ID`（`selection = "BUCKET_ID = ?"`，与照片分页同一套游标切片），显示名只用 `BUCKET_DISPLAY_NAME`。

**C8. 文件夹清单不能从「已加载的一页照片」推导**
现象：内置相册下拉里只列出最近加载的几张照片所属的相册，老相册看不到。
原因：文件夹列表若由 `photos` 推导，就会受分页范围限制。
做法：单独提供 `loadGalleryFolders()`，只查 `BUCKET_ID` + `BUCKET_DISPLAY_NAME` 两列并逐行累加张数（同样靠 CursorWindow 增量取窗）；下拉项显示「名称（张数）」，「全部照片」的张数取各相册之和。UI 侧 `GalleryPaging.withAllFolder()` 负责拼接；平台清单为空时退回用已加载照片推导（`GalleryPaging.folders`）。选文件夹后按 `bucketId` 重新从第一页查，而不是在已加载集合里过滤。

**C9. Android 8/9 的「存为新图」也要写权限**
现象：Android 8/9 上首次另存直接失败（`SecurityException`），但「修改原图」会正常弹权限框。
原因：另存走 `contentResolver.insert(MediaStore.Images...)`，API 26-28 仍需 `WRITE_EXTERNAL_STORAGE`；只有 API 29+ 的 scoped storage 才免权限。原实现只在 `MODIFY_ORIGINAL` 分支申请写权限。
做法：`requestWritePermission(assets, mode)` 按保存方式分流：`SAVE_AS_NEW` 在 API ≤ 28 走 `requestLegacyWriteStoragePermission()`，API ≥ 29 直接返回 true；失败文案单独给「未获得写入相册的权限」。

**C10. 相册深翻页交给 MediaProvider 分页，别在客户端跳过前 N 页**
现象：相册滚到几千张后越翻越慢，每次「加载更多」都要把前 N 页重新读一遍。
原因：不能把 `LIMIT/OFFSET` 拼进 `sortOrder`（会报 `Invalid token LIMIT`），早前只能在游标上跳过 `offset` 行，单页成本随页数线性增长。
做法：API 30+ 用 `ContentResolver.query(uri, projection, queryArgs, null)`，在 `Bundle` 里放 `QUERY_ARG_SQL_SELECTION(_ARGS)`、`QUERY_ARG_SQL_SORT_ORDER`、`QUERY_ARG_LIMIT`、`QUERY_ARG_OFFSET`，让 MediaProvider 在服务端分页；API 26-29 仍退回游标切片。`GalleryPaging.append` 继续按 id 去重并在「整页都是重复项」时判定到底，容错个别 ROM 忽略 LIMIT 的情况。见 `AndroidMediaStoreGallerySource.queryPhotos`。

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

**D6. `assetIdentifier` 非空 ≠ 一定能取到 `PHAsset`**
现象：有限照片权限下选了照片，回编辑页报「无法读取图片数据」，整张打不开。
原因：`PHPickerResult` 给了 `assetIdentifier`，但 `PHAsset.fetchAssetsWithLocalIdentifiers` 可能返回空（资产被删 / 不在当前可见范围）；此时仓储会把 identifier 当文件路径读，必然失败。
做法：选择器以「真的取到了 `PHAsset`」为分支条件（`phAsset != null`），取不到就退回 `itemProvider` 临时副本（只读、只能另存），不要构造 `uriOrPath = assetId` 的假路径。见 `IosPhotoPicker.resolvePickerResults`。

**D7. 分享扩展拉起主 App 不受支持，必须做队列兜底**
现象：从其他 App 分享到 ExifBox，偶尔主 App 不起来，照片也没进编辑器；事后手动打开 App 也不补收。
原因：`UIApplication.open` 在扩展里不是 Apple 支持的路径，失败也没有回调（`openHostApp` 直接忽略了 result）。
做法：扩展只负责把文件拷进 App Group `SharedImports/`；主 App 启动与回前台都调 `IosSharedImportBridge.scanPendingImports()`，用 `NSUserDefaults` 记录「已接收」名单去重，名单超过 100 条时按先进先出删除旧文件，避免目录无限增长。见 `iosApp.swift` 的 `onAppear` / `onChange(of: scenePhase)`。

## E. 时间与坐标

**E1. GPS 必须以 WGS-84 落盘**
现象：接国内地图后，照片位置整体偏移几百米。
原因：高德/腾讯等底图用 GCJ-02，EXIF 标准要求 WGS-84。
做法：展示前 `WGS-84 → GCJ-02`，回写前逆变换，境外坐标直接透传；转换逻辑集中在 `domain/usecase/CoordTransform.kt`，并有单测。当前尚未接入 UI（见 PROGRESS）。

**E2. EXIF 时间没有时区**
现象：同一张照片在不同时区打开，显示时间差 8 小时。
原因：`DateTimeOriginal` 是本地墙钟时间，时区信息在 `OffsetTimeOriginal`。
做法：解析/格式化统一走 `ExifDateTimeUtils`；写入时同步三个时间字段（`syncAllTimeFields`），**不写 `OffsetTime*`**——产品决定不提供时区编辑（见 PROGRESS），换算时间戳一律用 `currentUtcOffsetMinutes()`（设备当前时区）。UI 端日/月选择必须跨月 clamp（`NumberPicker` 已按 `daysInMonth` 限制）。

**E3. 文件名时间规则要防「假匹配」**
现象：`vacation_cover.jpg` 被解析出时间；`IMG_20230229_120000.jpg` 被当成合法日期。
原因：正则过于宽松 / 未校验日历。
做法：`FilenameTimeParser` 只接受已知模式（`IMG_yyyyMMdd_HHmmss`、截屏、`mmexport`/`wx_camera` epoch），并校验月末与闰年；测试里已覆盖非法用例。

**E4. 相对时间偏移是墙钟算术，不要掺时区**
现象：实现「+1 天」时若先按 `OffsetTimeOriginal` 转绝对时刻再转回，结果会差几个小时，跨时区照片更乱。
原因：`DateTimeOriginal` 是本地墙钟时间，用户要的是同一面钟上的加减；时区只影响绝对时刻，不影响「晚 1 小时」这件事。
做法：`ExifDateTimeUtils.addSeconds` 按「civil 日期 → 天序号 → 秒 → 加偏移 → civil 日期」计算，不读时区。照片原有的 `OffsetTime*` 原样保留，应用只读不写。

**E5. 「删掉时区编辑」必须连契约一起删，否则会留下半截实现**
现象：删了时间弹窗的时区滚轮，但 `MetadataPatch.newOffsetTime`、`BatchTimePlan.offsetTime`、`COMMON_OFFSETS` 还在，UI 传空串、控制器转 null，`OffsetTime*` 永远不写，属于「看起来支持、实际不生效」。
做法：决定不提供时区能力时，连同 `MetadataPatch` 字段、`BatchTimePlan` 字段、UI 参数与常量一起删掉，并把换算收敛到 `currentUtcOffsetMinutes()`；只保留 `parseOffsetMinutes` 用于**读取**既有照片的时区标签做展示/时间戳换算。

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

**F4. 撤销范围必须由「本次补丁」推导，不能靠快照猜**
现象：只改了时间，撤销却把相册日期改回 EXIF 时间；只改了定位，撤销却把原图定位删了。
原因：`restoreSnapshot` 只看快照：快照里 `latitudeWgs84 == null` 被当成「原本没有定位」（其实可能是读不到）；iOS 用 EXIF 时间覆盖 `PHAsset.creationDate`，而相册日期本来可能与 EXIF 不同。
做法：写入时用 `MetadataPatch.touchedRestoreScopes()` 记下 `TIME/LOCATION/TAGS`，随历史批次保存（`HistoryBatchSummary.restoreScopes`）；撤销只恢复这些分组。删除型恢复还要再用 `locationReadable` 兜底：读不到的定位绝不「清空」，只提示 `restoreLocationUnavailableWarning`。单测见 `MetadataPatchRestoreScopeTest` 与 `ExifEditorControllerTest.restoreOnlyReceivesScopesTouchedByTheBatch`。

## G. 多引擎主题（Miuix / Material / COUI）

**G1. 多引擎主题必须用「组件层 + 语义桥接」，不要在页面里判断风格**
现象：新增 COUI 后，若页面直接调 `MiuixTopAppBar`/`MiuixButton`，COUI 模式下会出现「COUI 背景 + Miuix 控件」的混搭；若只换 `COUITheme` 而不桥接，页面里的 `Text`/`Icon` 颜色字号不会跟随。
做法：页面统一走 `ui/theme/AppComponents.kt` 的 `App*` 封装（按 `LocalThemeStyle` 分支）；`AppTheme.kt` 把 COUI `colorScheme`/`textStyles` 桥接给 `MiuixTheme`，桥接关系由 `AppThemeBridgingTest` 锁住（改颜色/字号必须同步改测试）。新增页面/组件时先加 `App*` 封装，再改页面。

**G2. `coui-blur` 的 AAR 声明 minSdk 33，必须双保险**
现象：直接加 `coui-blur` 依赖，`processDebugMainManifest` 报 `uses-sdk:minSdkVersion 26 cannot be smaller than version 33`。
做法：`AndroidManifest.xml` 的 `<uses-sdk tools:overrideLibrary="top.yukonga.miuix.kmp.blur,io.github.suqi8.coui.kmp.blur" />` 放行；运行时再用 `isCouiMaterialSupported()`（commonMain expect/actual：Android 判 `SDK_INT >= 33 && isRuntimeShaderSupported()`，iOS 直接问 coui-blur）守卫。**不要在没有守卫的路径调用任何 coui-blur API**，Android 12 及以下会类加载失败。

**G3. COUI 17 材质分三处，能力不同**
- 顶栏「凝光」：`AppTopAppBar` 内用 `TopAppBarGlow(backdrop, scrollOffsetPx, isDark, baseColor)`，需要内容根 `Modifier.layerBackdrop(backdrop)` 捕获（`rememberTopBarBackdrop` 在 COUI + 支持 RuntimeShader 时创建，浅色与深色均启用）。可滚动页面（含编辑页）通过 `ScrollBehavior.glowScrollOffsetPx()` 随滚动渐显，无 `scrollBehavior` 的顶栏（查看器/首页）按 30dp 满强度喂值。**关键坑点**：`coui-blur` 的渐进模糊着色器会对 `alpha > 0.0039` 的像素做反预乘 `half4(color.rgb / color.a, 1.0)`，若捕获层未铺不透明底色，浅色下深色元素边缘会被还原成 100% 不透明粗黑边，深色下白字会被拉成浅灰带；因此在 `rememberCouiLayerBackdrop(onDraw = { drawRect(backgroundWithCard); drawContent() })` 先铺页面底色即可彻底消除。此外 `CouiTopAppBar`/`CouiSmallTopAppBar` 已内置 `BarClipShape`（高 + 24dp）负责 24dp 渐隐溢出，`BlurredTopBarBox` 在 COUI 下不可再套 `clipToBounds()` 或额外 `Spacer(24dp)`，否则会撑高 `topPadding`。
- 对话框：`CouiWindowDialog(materialStroke = true)` 只能做材质描边；窗口级毛玻璃要 `OverlayDialog` + `CouiScaffold` 的 PopupHost/`LocalPopupMaterialBlur`，Compose `Dialog` 拿不到另一个窗口的 backdrop，所以窗口对话框保持实心面板（已记录为产品边界）。
- 弹层/下拉：`CouiScaffold` 自带 `COUIPopupHost`，`OverlayDropdownPreference`/`OverlayIconDropdownMenu` 必须放在 `AppScaffold` 内。
做法：材质只在 `isCouiMaterialSupported()` 为真时启用，且受「毛玻璃」开关（`LocalEnableTopBarBlur`）控制；不支持的设备回退纯色。

**G4. COUI 只发布了 9 个基础图标**
`coui-ui` 的 `COUIIcons.Basic` 只有 ArrowRight/ArrowUpDown/Check/Close/More/Reset/Search/SearchCleanup/Sidebar；返回、撤销、重做、保存、筛选、锁、时钟等没有对应项。现状是这些位置继续用 `MiuixIcons.Symbol.*`（`BackNavigationIcon`、`PhotoEditorScreen` 工具栏、`RawTagsScreen` 等），属可接受的混搭；要彻底一致需自绘矢量图标，别为了图标再引入一套库。

**G5. COUI 没有导航模块**
`coui-ui`/`coui-preference`/`coui-blur` 都不含 nav，项目的 `NavDisplay` + `PredictiveBackHandler` 仍来自 `miuix-nav`。COUI 模式下的转场/预测性返回保持 Miuix 动效，是已知边界；不要为「完整 COUI」引入第三个导航库。

**G6. iOS 外观配置要自己持久化，布尔值不能用 `boolForKey` 判断「有没有存过」**
现象：`MainViewController` 不传 `appearanceOptions` 时，iOS 上切 COUI/COUI Monet、切明暗只存在内存里，重启回默认。
做法：`MainViewController` 用 `NSUserDefaults` 读写 `theme_style` / `theme_mode` / `enable_blur` / `enable_predictive_back`，经 `AppearanceOptions.onConfigChange` 回写；`boolForKey` 对缺失键返回 false，**开关类必须先用 `objectForKey` 判断「有没有存过」**，否则默认 true 的开关会被读成 false。

**G7. 启动窗口背景要跟随「用户强制主题」，且与引擎页面底色同源**
现象：`themes.xml` 只有 values / values-night 两套 `windowBackground`；用户强制浅色（系统深色）或强制深色（系统浅色）时，首帧会闪一下反色。三引擎并存后，Material 的页面底色是 `surfaceContainer`（深 ≈ #211F26 / 浅 ≈ #F3EDF7），沿用 Miuix 的 #242424 / 白会闪一帧色差。
做法：`MainActivity.updateEdgeToEdge()` 改为 `window.setBackgroundDrawable(ColorDrawable(appearanceLaunchBackgroundArgb(config, systemDark)))`，该函数（`ui/theme/AppTheme.kt`）是首帧底色的唯一来源：Miuix 白/#242424、COUI 灰/#000000、Material 取 `buildMaterialColorScheme(...).surfaceContainer`。首帧只取固定蓝色种子（不读系统动态色），单帧内看不出来。这不能替代 Compose 主题，只负责第一帧。

**G8. `material-color-utilities` 5.0 与 6.1 存在 ABI 冲突（`DynamicScheme$Platform`），COUI 不可直接走内置 `colorsFromSeed`**
现象：`miuix-ui:0.9.5-rc04` 传递引入 `material-color-utilities:6.1.0`，而 `coui-ui:2.1.0`（及 `material-kolor:5.0.1`）基于 5.0 编译；给 `CouiThemeController` 传入非空 `keyColor` 触发内置 `colorsFromSeed` 时，运行时抛 `NoClassDefFoundError: com/materialkolor/scheme/DynamicScheme$Platform`。
做法：工程显式锁定 `material-color-utilities:6.1.0`（不引入 `material-kolor` 5.x），Material 与 COUI Monet 均通过 `AppTheme.kt` 内的 `buildMaterialColorScheme` / `buildCouiMonetColors` 基于 6.1.0 直接生成 9 档风格 × 2 档规范配色，COUI 以 `lightColors`/`darkColors` 注入 `CouiThemeController` 绕开内置 `colorsFromSeed`。

**G9. Material 3 Expressive 嵌套 `MiuixTheme` 时必须保留 `LocalOverscrollFactory` 与按钮内 `LocalContentColor`**
现象：`MiuixTheme` 会覆写 `LocalOverscrollFactory` 为整表平移回弹，并让无显式 `color` 的 `MiuixText` 读取 `MiuixLocalContentColor`（忽略 M3 `Button` 提供的 `onPrimary`）。
做法：在 `MaterialExpressiveTheme` 内先捕获 `LocalIndication` 与 `LocalOverscrollFactory` 并在内层重新提供；所有可滚动页面改用 `rememberAppOverscrollEffect()`；在 `MaterialAppButton` 内把 `MaterialLocalContentColor` 桥接给 `MiuixLocalContentColor`。切换 9 档风格 / 2 档规范时 Material 侧也要有颜色过渡（`animateAsState()`），否则从 Miuix/COUI 切过来会有硬跳。

**G10. COUI 的 `materialStroke` 会连带把对话框按钮切成 material 填充，在未模糊的面板上等于不可见**
现象：COUI 下「修改时间 / 地理位置」等对话框的取消按钮看起来"没有背景"，而主按钮正常。
原因：`WindowDialog(materialStroke = true)` 会在内部 `LocalDialogMaterial provides true`（`DialogContentLayout.DialogSlotLocals`），`DialogButtonBar` 于是切 material 按钮：次要按钮填充是 `0xA6FFFFFF`（浅色 65% 白）/ `0x33FFFFFF`（深色 20% 白）。这层白色半透明是给"真的模糊过的窗口"用的；我们的面板是实心（窗口级毛玻璃需要 `OverlayDialog` + `CouiScaffold` 宿主，当前不做），白叠在浅灰面板上≈不可见。主按钮不受影响，因为 `recommendedColors` 是主题色实心填充。
做法：保留面板描边，但给按钮栏显式 `material = false`，走 `couiColorContainer8` 常规填充（浅色 8% 黑 / 深色 10% 白），次要按钮就有可见灰底。若以后真的做窗口级模糊，再把这层放开。（真机确认：COUI 取消按钮灰底可见。）

**G11. miuix-nav 想用 M3 Expressive 的弹簧，必须放开 `clampOvershoot`**
现象：想给 Material 转场直接复用主题的 `MotionScheme.expressive()`，照抄回去编译能过，但运行时 `NavSettleSpec.Spring` 的 `init` 会 `require(dampingRatio >= 1f || !clampOvershoot)` 抛异常——Expressive 的空间动效是欠阻尼弹簧（dampingRatio ≈ 0.8）。
做法：从 `MotionScheme.expressive().defaultSpatialSpec<Float>()` 转成 `SpringSpec`，读出 `dampingRatio / stiffness` 后按 `clampOvershoot = dampingRatio >= 1f` 传入（< 1 时放开过冲，这正是 Expressive 的回弹）；类型判断必须写 `spec is SpringSpec<*>`（泛型擦除，写 `<Float>` 编译不过），拿到的不是 `SpringSpec` 时退回默认弹簧。

**G12. 转场圆角：半径可以跟随屏幕，圆角集合必须按几何选**
现象：给三套转场统一加"与屏幕圆角一致"的裁剪。
做法：`NavDisplay(effects = NavDisplayEffects(cornerClipRadius = rememberNavSystemCornerRadius(), cornerClipMode = …))`。半径来源是 Android 的 `RoundedCorner` insets（读不到退框架 `rounded_corner_radius_bottom`，再没有就是 `0.dp`；非 Android 恒 0），为 0 时 `absoluteSquircleClip` 直接 `return this`、零成本。集合不能一刀切：横向滑入时只有**前缘**两侧的角与背景相接 → `NavCornerClipMode.Leading`；缩放卡片（Material 的 fade-through）四角都会露出背景 → `All`。裁剪只在 `depth ∈ (-1, 0)` 的转场过程中生效，停稳的整页不裁。（真机确认：COUI/Miuix 只圆前缘、Material 四角全圆，半径与屏幕角一致。）

**G13. COUI Monet 必须连"表面"token 一起映射，否则 CouiCard 会保留硬编码白/灰**
现象：COUI 开 Monet 后，页面背景已经着色，但卡片仍是中性白（深色是半透明白），有轻微色差。
原因：`buildCouiMonetColors` 只覆盖了 `backgroundWithCard` / `card` / `surface`，而 `CouiCard.defaultColors` 读的是 **`cardBackground`**，`Colors.kt` 里该参数的默认值是硬编码 `0xFFFFFFFF` / `0x1AFFFFFF`，与 seed 无关。`background` / `surfaceWithCard` / `bar` / `bottomBar` 同理，读它们的组件（Surface、导航栏）会各自保留默认值。
做法：先按明暗取 `couiLightColorScheme()` / `couiDarkColorScheme()` 作为底，再用**一份** `.copy(...)` 覆盖成 Monet 角色（顺带消掉原先 light/dark 两份逐字相同的参数清单）：`background → surface`、`backgroundWithCard`/`surfaceWithCard → surfaceContainer`、`bar`/`bottomBar → surfaceContainerLowest`、`card`/`cardBackground → surfaceBright`、`surface → surfaceContainerHigh`。回归测试 `couiMonetMapsCardAndBarSurfaces` 守住这几个映射。

**G14. material3 Expressive 的 `shapes` 参数没有默认值，漏传会静默落回经典重载**
现象：同一屏里按钮形状/按压形变不一致——`MaterialAppButton` 用 `Button(shapes = ButtonDefaults.shapes())`，而弹窗里写 `Button(onClick=…)`。
原因：material3 里 `Button` / `TextButton` 各有两个重载，expressive 那个是 `Button(onClick, shapes: ButtonShapes, …)`，**`shapes` 无默认值**；不传 shapes 的调用会绑定到经典 `Button(shape = ButtonDefaults.shape, …)`，于是没有按压形变。编译不会报错，属于静默降级。
做法：所有按钮统一显式传 `shapes = ButtonDefaults.shapes()`；另外 `AlertDialog.confirmButton` 在纯加载/进度弹窗里没有动作时要直接不渲染 `Row`，别留空占位。

**G15. 安装后的「存储占用」≠ APK 体积：release 会被 dex2oat AOT 编译**
现象：同一个应用，debug 装完约 20+ MB，release 装完却到 75 MB，而 release APK 明明更小。
原因：Android 的「应用大小」= APK + **dex2oat 产物**（`/data/app/…/oat/<abi>/` 下的 odex + vdex + art）+ 解压出的 so。debug 包带 `android:debuggable=true`，系统只用 `verify` 过滤器（不 AOT，靠 JIT），几乎不产物体积；release 非 debuggable 走 `speed`/`speed-profile`，产物可达 dex 的 1.5–1.8 倍。本仓库实测：未混淆 release dex 38.28 MB → 安装后 70 MB 量级，与 75 MB 吻合；debug dex 51 MB 却只占 20+ MB。
做法：解释体积时先区分「APK / 下载体积」与「安装占用」，别拿 APK 大小对比设置页数值。核对命令：`adb shell dumpsys package <pkg> | Select-String codePath,dexopt`，`adb shell cmd package compile -m verify -f <pkg>`（关 AOT，占用应回落）/ `-m speed -f <pkg>`（反向验证）。想真正减小安装占用只能减小 dex 本身（R8 + `isShrinkResources`），或让系统按 baseline profile 只编译热点。

**G16. R8 完整模式（full mode）缺类直接失败，反射目标必须显式 keep**
现象：给 release 打开 `isMinifyEnabled` 后构建失败：`Missing classes detected while running R8` → `com.materialkolor.scheme.DynamicScheme`（由 `coui-ui` 的 `colorsFromSeed` 引用）。
原因：AGP 8.0 起 `android.enableR8.fullMode` 默认 true（本工程未关闭），完整模式不再沿用兼容模式对库的宽松假设：缺类当错误、反射目标一律不自动保留。我们刻意不引入 material-kolor（ABI 冲突，G8）也从不调用 `colorsFromSeed`，所以正解是 `-dontwarn com.materialkolor.scheme.**`，不是退回兼容模式。
做法：`androidApp/proguard-rules.pro` 里保留 kotlinx.serialization 官方规则 + `$$serializer`、`-keep com.fmyron.exifbox.domain.**`、`-keep EditorRoute$*`；缺类先确认真的不会执行再 `-dontwarn`。体积基准：release APK 14.39 MB → 2.44 MB、dex 38.28 MB → 4.33 MB。完整模式下**必须真机回归**序列化路由、弹窗与写回链路，R8 裁错只在运行时暴露。

**补充（2026-12-06，中文写入）**：androidx.exifinterface 的中文写入走反射读 `ExifAttribute` 的 `mAttributes` / `mXmpFromSeparateMarker`，这两个字段与 `ExifInterface$ExifAttribute` 类同样必须显式 keep。release mapping 里它们会被改名成 `zl0` / `f` / `t`，`Class.forName` 与 `getDeclaredField` 直接落空，中文被按 ASCII 写成 `?`（只警告、不崩溃）。验收方式：`androidApp/build/outputs/mapping/release/seeds.txt` 应能看到 `ExifInterface: java.util.HashMap[] mAttributes` 与 `ExifInterface$ExifAttribute`，且 `mapping.txt` 里该类保持原名。

**G17. COUI 数字滚轮的点击音跟随系统"触摸提示音"，且滚轮本身自带触觉反馈**
现象：release 包（R8）里 COUI 数字滚轮点击无声，第一反应是 R8 裁掉了资源或代码。
原因：`coui-ui-android` 的 `PickerPlatform.android.kt` 只在 `Settings.System.SOUND_EFFECTS_ENABLED != 0` 且 `soundId != 0` 时才 `SoundPool.play`（走 `STREAM_SYSTEM`），系统触摸提示音关闭就是静默；而 `CouiNumberPicker` 另有**独立触觉反馈**（`rememberCouiScaledHaptic`，强度随滚轮速度 50–100%、25ms 节流），声音只是附加项。实测该现象与 R8 无关：旧 R8 包 dex 里仍含 `COUINumberPickerSound`、包内仍含 ogg（被资源混淆重命名为 `res/hC.ogg`）。
做法：此现象**不要**改混淆或关资源收缩，先确认系统「触摸提示音」与铃声模式。若产品要求"无视系统开关发声"，应新增应用内开关并走 `AudioAttributes(USAGE_ASSISTANCE_SONIFICATION)`，**不要**挂 `STREAM_MUSIC`（会与音乐混播、静音模式下突兀，也与 ColorOS 原生行为不一致）。`res/raw/keep.xml` 的 `tools:keep="@raw/coui_numberpicker_click"` 与 `-keep NumberPickerClickSound` 作为资源收缩保险保留即可。

**G18. 两个引擎的 `NumberPicker` 都只有一个带默认 `textStyle` 的重载**
现象：`AppNumberPicker` 为每种引擎写了「传 textStyle / 不传」两套参数完全相同的调用，共四份。
原因：`CouiNumberPicker` 的签名是 `textStyle: TextStyle = COUITheme.textStyles.headlineM`，`MiuixNumberPicker` 是 `textStyle: TextStyle = MiuixTheme.textStyles.title1`——都是**非空带默认值的单一重载**，所以 `textStyle = textStyle ?: 引擎默认值` 与「不传」完全等价。
做法：每个引擎只调用一次并显式补默认值，避免四份参数表各自漂移；改这类合并前先核对库的默认值，别凭"看起来一样"就合并。

**G19. 主题切换会重建 `content` 子树，主题内的 `LaunchedEffect` 会重跑**
现象：切 Miuix / Material / COUI 后，上一次系统分享导入的照片被重新导入一遍，当前编辑会话被重置且没有「放弃修改」确认。
原因：`ExifBoxTheme` 是三个互斥分支，`content()` 的调用点在切换时从一棵子树搬到另一棵，整棵子树被销毁重建；`LaunchedEffect(sharedImportEvent.eventId)` 虽然 key 未变，但作为新组合重新启动。而事件源（Android 的 `mutableStateOf` / iOS 的 `StateFlow`）消费后不清空，事件常驻，于是重放。
做法（2026-12-07 改为结构修复，幂等只作兜底）：把分享事件消费与导航动作一起放在 `ExifBoxTheme` 之外——主题切换只重建 UI，不再重跑消费；事件源消费后清空（Android 回调 `onSharedImportConsumed`，iOS 的 `Channel` 天然只能取一次）；Android 另给启动 Intent 打「已消费」标记，配置变更重建 Activity 时不会用同一个 Intent 再导入一次（进程被杀后系统重建的 Intent 不带标记，冷启动恢复导入不受影响）。

**G20. COUI 2.3.0 起 backdrop 底色用 `backgroundColor`、顶栏滚动偏移用 lambda 重载**
现象：给 `rememberLayerBackdrop` 传自定义 `onDraw = { drawRect(bg); drawContent() }` 铺底时，整棵子树会在捕获层里被录制两次；在组合阶段读取 `scrollBehavior.glowScrollOffsetPx()` 会让顶栏随每一帧滚动重组。
做法：`rememberCouiLayerBackdrop(backgroundColor = bg)`（底色只进捕获、屏幕仍显示真实背景）；`TopAppBarGlow(scrollOffsetPx = { couiBehavior?.let { it.state.glowScrollOffsetPx } ?: fallbackPx }, …)` 把读取推迟到绘制阶段——2.3.0 的 `ScrollBehavior.glowScrollOffsetPx()` 扩展函数标注了 `@Composable`，在非组合的 lambda 里会编译失败，要读 `state.glowScrollOffsetPx` 属性（旧 `Float` 重载仍保留，但不要用）。2.3.0 移除了 `Chip`/`SuggestionChip`/`IconChip`/`ChipGroup` 的 `materialEffect`（本项目未用）；`coui-blur` 的 AAR `minSdk` 仍为 33。

## H. Compose 性能

**H1. 转场期间不要组合重内容：等 `isRunning` 停稳再提交**
现象：进入内置选择器（首屏 120 张网格）时转场明显顿。实测矩阵：把该页转场改成 `NavTransitions.None` → 瞬间切入后**完全顺滑**；Miuix 关掉顶栏模糊 → **仍然顿**；把「数据提交」拆成三次（照片/文件夹/预取）→ **更顿**；合并回一次 → **与原来无差别**。
结论：成本在「滑入期间每帧同时绘制两页」，而进入页正好在这段动画里组合网格与缩略图；与顶栏模糊、与状态提交次数都无关。
已核对排除项：`NavDisplayEffects` 默认 `enableCornerClip = true` 但半径 `0.dp`，`absoluteSquircleClip` 四角全 0 时直接 `return this`（零成本）；scrim 只是全屏纯色。
做法：提交数据前等转场停稳——读 `LocalNavTransitionScope.current.isRunning`，`withFrameNanos` 轮询到 false，配 `withTimeoutOrNull(800ms)` 兜底；滑入期间这一页保持轻量（只有顶栏 + 加载指示，**不要**放图片网格），重内容在停稳后一次性组合。
取舍：miuix-nav 默认的程序化转场是 **500ms** tween，所以内容会比「边滑边出」晚这一段。三条提速路都试过并否决——阈值式提前放行（`|relativeDepth| < x`）会把重帧塞回动画尾段；给该路由单独配 280ms 的 `navGraphicsTransition` 能减半等待但破坏全局转场一致；骨架屏则只是换观感、不减少等待。**当前决定：接受这段延迟**（顶栏 + 加载指示可见），不在动画窗口里插入重内容。真要提速只走「进页前预取」：宿主在点击时 `scope.async` 发起首屏照片 + 文件夹查询，页面挂载后 `Deferred.await()` 复用这次结果（消费一次即置空，避免二次进入读到过期数据），不要重复发第二次查询。注意收益只体现在「查询慢于转场」的大相册——小相册本来就在转场结束前查完，观感不变。

**H2. 跨页面预取的引用"挂载即移交"，发起前先取消上一次**
现象：点「选择照片」进入内置选择器后**立刻返回**，之后再进相册，网格永远是上一次的快照（新拍的照片刷不出来），只能重启应用恢复。
原因：预取是宿主持有的 `Deferred`，约定由选图页在 `LaunchedEffect` 里 `await()` 后回调 `onPrefetchConsumed()` 置空。但用户在 `await()` 期间返回会让 effect 被取消、`CancellationException` 直接抛出，跳过了置空；宿主仍持有旧 `Deferred`，而发起侧又用 `if (galleryPrefetch != null) return` 拦截，于是再也不会重新查询。
做法：① **消费侧**在 `await()` **之前**就调 `onPrefetchConsumed()`（先接管引用，之后无论取消还是失败都不会泄漏）；② **发起侧**不用 `!= null` 提前返回，改成 `galleryPrefetch?.cancel()` 后再重新 `async`。任何"宿主预取 → 页面消费一次"的缓存都适用这两条；只做 ① 仍会留下"预取发起但页面没进"的残留。

## I. iOS 与 Kotlin/Native

**I1. Foundation 成员多为扩展属性，缺 import 只报 "Unresolved reference"**
现象：`iosMain` 里 `nsDict.allKeys`、`NSTimeZone.localTimeZone`、`date.timeIntervalSince1970`、`alloc<IntVar>().value` 全部报未解析，像是 SDK 版本不匹配。
原因：这些是 ObjC 类别/CF 指针的**扩展属性**，要显式 `import platform.Foundation.allKeys` / `platform.Foundation.localTimeZone` / `platform.Foundation.timeIntervalSince1970` / `kotlinx.cinterop.value`；编译器不会自动带入。同文件里通常已经有类似 import（如 `dateWithTimeIntervalSince1970`），缺哪个补哪个。
重要事实：**Windows/Linux 上可以跑 `:composeApp:compileKotlinIosArm64` 做 klib 级编译验证**（用预编译 platform klib，不需要 Xcode）。2026-12-06 首次跑通就发现 `iosMain` 一直有四处在报错——此前"本机不能编译 iOS"只对**链接/运行**成立，对**编译**不成立。改 `iosMain` 后必须跑这一条。

**I2. iOS 原地改定位只写 `PHAsset.location`，文件 EXIF GPS 不会跟着更新**
现象：用户在相册里改过位置，ExifBox 改完再撤销，位置回到拍照时的坐标（或反过来，明明清空了却冒出来）。
原因：`readMetadata` 以前优先取文件 GPS，把它存进 `structured.latitudeWgs84`；而 `restoreSnapshot` 又把同一组值写回 PhotoKit 的 `PHAsset.location`——快照来源与写回目标不是同一个东西。
做法：`StructuredMetadata` 增加 `assetLocationLatitude/Longitude` 与 `assetLocationReadable`，读取时单独存一份相册位置（`readable` 用于区分"相册里没有位置"与"读不到"）；撤销定位优先用这份相册快照（`null` 表示当初就是空的，应清空），只有拿不到 `PHAsset` 的旧数据才退回文件 GPS。

**I3. 分享导入队列的"去重上限"不能决定文件生死**
现象：一次从分享扩展送进 100 张以上照片，最早那批在首次交付前就消失。
原因：`rememberHandled` 把「去重名单超过 100 条」和「删除最旧临时文件」绑在一起，而调用方又是**先标记、后 emit event**：批量超过上限时，最早那批 pending 文件在标记的同一刻被删掉，随后 `emitEvent` 因文件不存在把它们过滤掉。
做法：把顺序反过来（先 emit、后标记）；去重名单只负责去重，文件改由 `pruneDeliveredFiles` 按「已在名单里 + 修改时间超过 7 天」单独清理——未交付的文件永远不删，工作台还在用的副本也不会被淘汰。

**I4. `NSUserDefaults.setObject` 不接受 Kotlin `List`：必须显式转 NSArray**
现象：分享导入去重名单写入后读不回（或运行时抛 `NSInvalidArgumentException`），导致每次回前台都重投同一批照片。
原因：`setObject(value: Any?, forKey:)` 的形参是 ObjC `id`，Kotlin `List` 没有对应的 property-list 表示；K/N 只在明确的集合类型边界做转换，`id` 不保证。
做法：写入前用 `NSMutableArray` 逐个 `addObject`（或 `list as NSArray`）再 `setObject`；读取继续用 `stringArrayForKey`。此类改动 klib 编译通过不代表运行时正确，必须真机/模拟器跑一次。

**I5. 分享导入事件用 `Channel` 而不是 `StateFlow`**
现象：冷启动时「URL 直达的新分享 B」与「前台补收的遗留 A」先后发事件，A 到了、B 消失，且 B 已被标记已投递，永远补不回来。
原因：`StateFlow` 只保留最新值，且在收集器挂载前的多次赋值会被合并；事件一旦被标记 handled，`scanPendingImports` 不会再投。
做法：改用 `Channel(UNLIMITED)` + `receiveAsFlow()`，收集器挂载前的事件会缓存；`collectAsState(initial = null)` 承接。消费侧仍建议按 `eventId` 幂等。

**I6. 外部 URL 传进来的分享文件名不能直接拼进路径或写入清理名单**
现象：`exifbox://import?files=` 中的参数由外部 URL 传入，若直接做 `URLByAppendingPathComponent`，`..` 或 `/` 会逃逸到 `SharedImports` 之外，且异常条目一旦写入去重名单会在 7 天后触发 `removeItemAtPath` 误删。
做法：入口处先走 `SharedImportPathGuard.isSafeFileName` 拒绝空白、`.`、`..`、路径分隔符与 `\u0000`，再对 `standardizedURL` 做目录前缀包含检查；读写删和写入去重名单前都必须通过同一边界函数，不合规则直接忽略或从去重名单剔除。
**I7. PhotoKit 的 `location` / `creationDate` 与文件 EXIF 是两套事实**
现象：iOS 原地改时间/定位只写 `PHAsset.location` / `PHAsset.creationDate`，文件 EXIF 里的 GPS 与时间不会跟着改。清空定位后文件 GPS 仍在，按文件读会把已清除的坐标又显示出来；反过来，相册没有位置、文件里仍有 GPS 的照片（第三方导入或相册侧移除过定位）分不清「确实没有定位」还是「读不到相册定位」。
做法：主坐标与展示时间一律以相册为准（相册为 nil 才算「无定位」「无时间」），文件值只用于「另存为新图」与撤销快照。相册无位置而文件有 GPS 只是两套事实不一致，不代表「读不到」：相册位置总能读到，撤销按相册快照回写就是完整复原，不要为此引入 `locationReadable = false` / `partialRestore`（那是 Android 独有场景：未授予媒体位置权限时系统会从流里剥掉 GPS）。文件里的 GPS 残留只在「存为新图」时体现。展示用的派生时间放 `StructuredMetadata.displayDateTimeOriginal`，`dateTimeOriginal` 保留文件原值，否则撤销会把派生时间当原值写回 EXIF；展示值的派生要放在 `readMetadata`（读路径），不要用控制器保存后补的会话级覆盖（重启即失效）。
**I8. 分享导入「入队」不等于「消费」：必须在加载结束后 ACK**
现象：iOS 分享桥把文件放进 Channel 后立刻写 `NSUserDefaults` 去重名单。进程在收集/加载前被杀，事件随 Channel 消失而文件已进名单，之后每次扫描都被过滤，7 天后被 TTL 删除——用户分享的照片永久丢失。另：Compose 用 `collectAsState` 承接 Channel 时，连续两个事件会被合并成最后一个。
做法：入队只登记内存 in-flight，同一时刻只允许一批在飞；加载真正结束（成功或全部读取失败）回调 `acknowledgeHandled` 写名单并投递下一批；取消不结算。判据是「加载结算」而不是「入队」，文件名与路径校验仍走 `SharedImportPathGuard`。

**I9. Android 分项隐私清理必须同时删 XMP 副本**
现象：清定位/设备/时间只删 EXIF/TIFF IFD 标签，同一份数据还以 XMP 属性存在（`exif:GPSLatitude`、`xmp:CreatorTool`、`tiff:Software`、`dc:creator`），其它看图软件仍能看到，而界面报告清理成功。
做法：`XmpCleaner` 按属性名删属性式、元素式（含 `rdf:Seq/Bag/Alt` 容器）与空元素写法；删不掉或写回失败要返回可解释警告，不能报「清理成功」。注意 XMP 属性名大小写不统一（`dc:creator` 是首字母小写、`tiff:Artist` 是大写），匹配要忽略大小写；全量清理（删除整块 XMP）不需要这一步。
**I10. 撤销历史读不出来 ≠ 空历史**
现象：`HistoryStore` 读取/解析失败被 `runCatching` 兜成空列表，冷启动显示「暂无记录」；用户随后保存一次，就会用「仅本次会话的新批次」整份覆盖磁盘上的 JSON（Android `saveBatches` 是原子 rename 全量覆盖），旧记录永久丢失。
做法：读取返回 `HistoryLoadResult`（Loaded/Corrupted/Missing），坏 JSON 用 `decode` 返回 null 表达；坏文件先改名 `*.corrupt-<时间戳>` 隔离再开新记录，连改名都失败时本会话禁止落盘并在历史页提示。落盘失败同样要写进历史页提示（编辑页状态栏看不到），不要静默。

**I11. 撤销历史快照必须排除系统备份**
现象：快照含 GPS、机身/镜头序列号、作者、版权等敏感信息；Android 默认 `allowBackup=true` 会把 `filesDir` 一起传 Auto Backup，iOS 的 Application Support 默认进 iCloud 备份。
做法：Android 用 `fullBackupContent`/`dataExtractionRules` 排除 `files/history/`；iOS 给历史目录与文件设置 `NSURLIsExcludedFromBackupKey`。新增持久化目录时先问一句「要不要进备份」。
**I12. 平台写入提交后，取消不能让结果消失**
现象：`runWriteBatch` 把 `apply()` 的 `CancellationException` 当作「这张没写」；但 Android 的 `withContext(Dispatchers.IO)` 与 iOS 的 `suspendCancellableCoroutine` 在写入已提交后仍可能因取消而丢弃返回值——原图改了、历史没记；另存则会多出一张重复照片。
做法：单张写入放进 `withContext(NonCancellable)`，取消只在两张之间生效（循环开头 `ensureActive()`，循环结束再查一次）；`refreshBundles` 遇到取消立即停止继续读取。测试里不要用「fake apply 抛 CE」模拟取消，改成取消所在协程（`scope.children.cancel()`），否则测的是异常分支而不是取消语义。控制器里的独立提交型操作（如导出静态照片）同样要把「调用仓库 + 结果写回 state/提示」整体包进 `withContext(NonCancellable)`，否则平台已落库而结果在取消时被丢弃。
**I13. ImageIO 写原始 Tag 的类型必须匹配**
现象：`CGImageMetadataSetValueWithPath` 要求 value 类型与属性期望类型一致（数值属性给 `CFString` 会返回 false）；此前一律按字符串写且丢弃返回值，数值 Tag 看起来「保存成功」其实没写进去。
做法：先按 `CFString` 写，失败再按 `CFNumber`（能解析成数字时）重试；两次都失败就把 Tag 名收集起来随保存结果给警告，不能静默。

**I14. 分享/选择器入口要逐 URI 隔离异常并给事件排序**
现象：`uris.map { uriToAssetRef(it) }` 外层没有 try/catch，`contentResolver.getType` 一抛就整批失败（异常进主线程还会崩）；`onCreate` 与 `onNewIntent` 各自 `launch`，后完成者直接覆盖状态槽，旧事件可能盖掉新事件。
做法：逐 URI `runCatching`（坏一张只丢一张），一张都没成功就提示；状态槽用单调递增的事件序号判序，`eventId <= 已投递` 直接丢弃。
**I15. Kotlin/Native 的 String 与 NSString 是两套类型，不能 as 强转**
现象：`HistoryCodec.encode(...) as NSString` 只产生编译警告 `This cast can never succeed.`，运行时抛 `ClassCastException`（iOS 历史从未落盘）。`NSString.stringWithContentsOfFile` 返回的已是 Kotlin `String`，不需要也不能再转 `NSString`。
做法：写 UTF-8 文本用 `encodeToByteArray()` + `usePinned { NSData.dataWithBytes(pinned.addressOf(0), size.toULong()) }`，空字节传 `NSData.dataWithBytes(null, 0u)`，再 `data.writeToFile(path, true)`；`dataWithBytes` 会拷贝，pin 结束后可安全释放。编译器对「必然失败的强转」只给警告，涉及 K/N 桥接类型转换时必看 iOS klib 编译警告。
