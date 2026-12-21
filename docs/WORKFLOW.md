# WORKFLOW.md — 开发、构建与验证流程

目标：拿到仓库后能在一个回合内跑通测试与 Debug APK，并且清楚「改了哪类东西要验证什么」。
产品与架构见 [`PROJECT.md`](./PROJECT.md)，写法约定见 [`CONVENTIONS.md`](./CONVENTIONS.md)。

## 1. 环境要求

| 项 | 要求 |
| --- | --- |
| JDK | **21+**（`jvmTarget = 21`，Compose/Miuix 1.13 字节码要求；用 17 能编译主代码但跑不了单测） |
| Android SDK | Platform 37.2、Build-Tools 37.0.0；配好 `ANDROID_HOME` 或 `local.properties` 的 `sdk.dir` |
| Gradle | 只用 wrapper（`gradle-wrapper.properties` 锁定 9.9.3），不要用系统 Gradle |
| iOS | macOS + Xcode 16+、`xcodegen`（`brew install xcodegen`） |
| 网络 | 首次构建需下载 Gradle 发行版与 Maven 依赖 |

Linux / Windows 上 Apple target 会自动跳过（`gradle.properties` 里 `kotlin.native.ignoreDisabledTargets=true`），因此本机只能验证 Android 与共享逻辑。

## 2. 命令速查

> Windows 把 `./gradlew` 换成 `.\gradlew.bat`；其余平台用 `./gradlew`。在仓库根目录执行。

| 目的 | 命令 |
| --- | --- |
| 共享逻辑单测（`commonTest`） | `./gradlew :composeApp:testAndroidHostTest --console=plain` |
| 构建 Debug APK | `./gradlew :androidApp:assembleDebug --console=plain` |
| 构建 Release APK（R8） | `./gradlew :androidApp:assembleRelease --console=plain`（产出未签名包，见下） |
| 只编译共享模块 | `./gradlew :composeApp:assemble --console=plain` |
| 清理 | `./gradlew clean` |
| 查看可用任务 | `./gradlew :composeApp:tasks --all`（任务名会随 AGP 版本变化，找不到 test 任务时先跑这个） |

APK 产物：`androidApp/build/outputs/apk/debug/androidApp-debug.apk`。
单测报告：`composeApp/build/reports/tests/`。

### 2.1 Release 构建（R8）与签名

- `androidApp/build.gradle.kts` 的 `release` 开了 `isMinifyEnabled + isShrinkResources`，规则在 [`androidApp/proguard-rules.pro`](../androidApp/proguard-rules.pro)。R8 走 AGP 默认的**完整模式**（`android.enableR8.fullMode` 默认 true，本工程未关闭）。
- 体积基准（2026-12-06 实测）：未混淆 release 14.39 MB / dex 38.28 MB → R8 后 **2.44 MB / dex 4.33 MB**；Debug 20.85 MB。
- Gradle 产出的是 `androidapp-release-unsigned.apk`，**不能直接安装**。测试用临时签名：

  ```powershell
  $signer = "$env:LOCALAPPDATA\Android\Sdk\build-tools\37.0.0\apksigner.bat"
  & $signer sign --ks "$env:USERPROFILE\.android\debug.keystore" --ks-key-alias androiddebugkey `
      --ks-pass pass:android --key-pass pass:android build\ab\out.apk
  ```

  正式分发请用 Android Studio 的 *Generate Signed App Bundle / APK* 或自己的 keystore，不要用 debug key。
- R8 报 `Missing classes detected` 时：**留在完整模式补规则**（`-dontwarn` 或补真实依赖），不要为省事退回兼容模式。本项目已为 `com.materialkolor.scheme.**` 加了 `-dontwarn`（COUI 的 `colorsFromSeed` 引用它，但我们从不调用，见 LEARNINGS G8）。
- release 装到设备后的「存储占用」会明显大于 APK：系统还会 `dex2oat` 生成 odex/vdex/art（详见 LEARNINGS G15）。

## 3. 日常改动循环

1. 从 [`PROGRESS.md`](./PROGRESS.md) 的「下一步」或用户需求挑一件，确认它没被做过。
2. 读相关源码 + 对应文档（改行为读 PROJECT，改写法读 CONVENTIONS）。
3. 能在 `commonMain` 解决的先写共享层；需要平台能力时先改接口，再同时补两端实现。
4. 纯逻辑补 `commonTest`；跑单测。
5. 跑 `assembleDebug`，按第 5 节的清单做验证。
6. 更新 `PROGRESS.md`（完成/推迟/发现问题），必要时补 `LEARNINGS.md`。
7. 提交：`<type>: <祈使句描述>`。

## 4. iOS 流程（仅 macOS）

```bash
cd iosApp
xcodegen generate        # 以 project.yml 为唯一事实源，不要手改 .xcodeproj
open ExifBox.xcodeproj
```

- Xcode 的 preBuild 脚本会自动执行 `./gradlew :composeApp:embedAndSignAppleFrameworkForXcode` 产出 `ComposeApp.framework`；因此构建机需要能跑 Gradle 与 JDK。
- 如需先单独验证 Kotlin 侧编译，可跑 `./gradlew :composeApp:linkDebugFrameworkIosSimulatorArm64`。
- **Windows / Linux 也能做 klib 级验证**：`:composeApp:compileKotlinIosArm64` 用预编译的 platform klib，能在没有 Xcode 的机器上抓出 `iosMain` 的编译错误（扩展属性缺 import、API 名字写错等）。它不链接、不产出可运行产物，真机行为仍需 macOS。改 `iosMain` 后至少跑这一条，别把「本机不能编译 iOS」当借口。
- 签名三处必须一致：宿主 `com.fmyron.exifbox`、扩展 `com.fmyron.exifbox.ShareExtension`、App Group `group.com.fmyron.exifbox`（两个 target 的 entitlements 都要开）。
- 扩展 target 有 `APPLICATION_EXTENSION_API_ONLY = YES`，且**不得链接 ComposeApp**（内存红线）。
- URL Scheme `exifbox` 已注册在 `iosApp/iosApp/Info.plist`；扩展通过 `exifbox://import?files=...` 拉起主 App。

## 5. 按改动类型的验证清单

### 5.1 纯逻辑 / 领域层

- 跑 `:composeApp:testAndroidHostTest`，新增用例必须覆盖边界（闰年、月末、非法文件名、负数/极值坐标、批量差异判断）。

### 5.2 共享 UI（`commonMain`）

- Android 模拟器或真机：深浅色切换、字体放大、横竖屏、系统返回手势。
- 底部 sheet / dialog：能点外部或返回键关闭；快速连点不崩；`show` 切换时有退出动画。
- 批量模式：多选后差异字段显示「多个值」，保存成功后 `pendingPatch` 被清空。

### 5.3 Android 写回与权限（**必须真机**，模拟器 MediaStore 行为不可靠）

- 同一批先填新坐标、设拍摄时间和作者，再勾选清理定位与时间。回读确认 GPS 与拍摄时间均未写回，作者修改仍保留。另存与动态照片静态导出后确认新图正常出现在系统相册中。

- 原地改时间（JPEG）：系统相册排序与 `DATE_TAKEN` 同步变化；文件 `lastModified` 更新；界面重新读出的时间与写入一致。
- 另存新图：新文件名带 `_edited` 后缀，入库不残留空条目（失败时会删除占位记录）。
- 权限：拒绝 `createWriteRequest` 后提示「用户取消了原图修改授权」，不崩溃；API 29 的 `RecoverableSecurityException` 重试路径需在 Android 10 设备上走一遍。
- 权限（Android 8/9）：只给读权限时首次「存为新图」应弹出写权限申请，拒绝后提示「未获得写入相册的权限」，不能报通用失败。
- 权限（已可写）：本应用自己「存为新图」的副本、或已授权过的照片，再次「修改原图」**不应再弹系统授权框**（写前用可写描述符探测）。
- 权限（SAF 只读）：用系统文件选择器选一个只读文档（只读网盘/仅查看目录），应直接置灰「修改原图」，而不是保存时才报错。
- 克隆另存权限：设置「存为新图」后走克隆页写入，Android 8/9 应先弹写权限（拒绝后提示「未获得写入相册的权限」）；API 29+ 不弹、直接入库。
- 选择器并发守卫：文件选择器 / 系统照片选择器挂起期间，首页「选择照片」与编辑页「添加照片」不应能再次点出第二个选择器；取消选图后功能恢复正常（守卫复位）。
- 权限（定位脱敏）：拒绝 `ACCESS_MEDIA_LOCATION` 但保留相册读权限，打开一张本机有 GPS 的照片并只改时间 → 保存 → 历史页撤销：**原图定位必须还在**，状态栏给出「定位未能恢复」提示。
- **撤销历史持久化**：改一张原图 → 杀进程重开 → 历史页仍能看到并可撤销；故意把 `files/history/edit_batches.json` 写坏后重开 → 历史页提示「读取失败，已另存为 …corrupt-…」且旧文件仍在，新记录照常落盘。
- **备份排除**：`adb backup -include com.fmyron.exifbox`（或 Android 12+ 备份检查）不应包含 `files/history/`；iOS 用 Xcode 查看 `Application Support/ExifBox/` 的 `com.apple.metadata:com_apple_backup_excludeItem` 扩展属性。
- 红线：RAW 返回「只读查看」；HEIC 原地返回「不支持原地写入」；HEIC 另存返回明确格式说明；Motion Photo 原地 `ALL_METADATA` 被拦截。
- 只读来源：用系统 Photo Picker 或第三方 App 分享一个 `picker` 类 URI，确认只能另存。
- GPS：确认能读到经纬度（`ACCESS_MEDIA_LOCATION` + `setRequireOriginal` 生效）；清定位后系统相册地图不再显示。
- **XMP 副本**：对带 XMP 的照片（相机/修图 App 导出的 JPEG 常见）只勾「位置」清理 → 保存后用 ExifTool 或第三方看图 App 检查，`exif:GPS*` 也必须消失；只勾「设备」时 `xmp:CreatorTool`/`tiff:Software`/`dc:creator` 同步消失；若界面出现「XMP 中的同类数据未能全部清除」的警告，说明该文件的 XMP 结构超出定点删除能力，属已知降级，不能当作清理成功。
- **独立 XMP 段中文保留**：用相机/修图 App 导出、XMP 单独成段（不在 EXIF/TIFF 内）且 XMP 中带中文（如 `dc:title`/`dc:description`）的 JPEG，只勾「位置/时间/设备」清理 → 保存后回读中文正常，且不出现「XMP 清理失败」的假警告（覆盖 `setUtf8XmpAttribute` 写分体标记的返回路径；单测只能断言字段存在，需真机验证）。
- 相册深翻页：准备 1000+ 张照片的相册，连续滚动 5 屏以上，确认速度不随页数明显变慢、无重复项、到底后停止加载。
- 切换文件夹竞态：在「加载更多」进行中切到另一个文件夹，新列表里不能出现上一个文件夹的照片。

### 5.4 iOS 写回（真机）

- 使用能从图片属性读到方向、但元数据中缺少 `tiff:Orientation` 的样本，全清另存后回读方向值，并确认照片显示方向与原图一致。

- 重复 Android 的定位、时间与作者组合测试。另存后回读文件的 GPS 与 XMP，并确认相册无关联定位。用含非默认方向、ICC 与 HDR 增益图的样本确认全清理仍保留这些信息。

- 仅改时间/定位：走 PhotoKit 快速路径；Live Photo 仍能播放、iCloud 状态不变。
- 改其他 EXIF / 隐私清理：只能另存；新图在相册里的时间与定位正确。
- **清理必须回读**：另存后把文件导出到 Mac，用 `exiftool -a -G1` 检查——`LOCATION` 清理后不应再有 `GPS:*` 与 `XMP:GPS*`；`TIME`/`DEVICE` 清理后对应标签消失，但 `Orientation`、ICC、宽高仍在；再看一次 HDR 增益图（`-ee` 或 Preview 检查高光）是否存在。
- **定位往返**：写入一个南半球坐标（如 `-33.8688, 151.2093`），保存后重新进编辑页应显示同一坐标；系统相册地图位置正确（验证 `GPSLatitudeRef=S` 生效）。
- `ALL_METADATA`：竖拍照片仍竖直，P3 / HDR 不发灰。
- iCloud 原图（开启「优化 iPhone 储存空间」）：断网时给出网络提示；联网时能看到进度回调（UI 展示待做）。
- 分享导入：扩展 → 主 App 收到文件，`canModifyOriginal=false`，只能另存。
- 有限照片权限：设置里只授权部分照片，再从 PHPicker 选一张「未授权」的照片，应能正常打开（退化为临时副本，只能另存），不能报「无法读取图片数据」。
- **提示与偏好**：在编辑页触发一次 toast（如撤销失败/保存警告）→ 提示跟随当前主题样式、约 2 秒后消失；切 Miuix / COUI / Material 与明暗后再次触发样式仍一致。设置里把「保存方式」改为「存为新图」→ 杀进程重开 → 设置仍保持「存为新图」（NSUserDefaults 持久化）。
- **历史持久化**：改一张照片 → 杀进程重开 → 历史页仍有该批次并可撤销；把 `Application Support/ExifBox/history_batches.json` 写坏重开 → 提示隔离路径且旧文件保留。
- **稳定性**：对同一张照片反复「保存 → 撤销 → 另存新图」多轮，不应崩溃（验证 `rewriteMetadataLosslessly` 的 CGImageSource/CGImageMetadata 释放与分体 XMP 写回）。

### 5.5 分享入口

- Android：相册/文件管理器/微信分别用单张与多张分享，确认 `ACTION_SEND` 与 `ACTION_SEND_MULTIPLE` 都能进入工作台。
- Android 分享后切主题 **不能重开编辑页**：分享进入编辑页 → 保存并返回首页（或直接返回）→ 设置里依次切 Miuix / Material / COUI 与明暗 → 应停在设置页；杀进程重开 App 也不应自动再导入同一批照片。
- Android 配置变更：分享后旋转屏幕（Activity 不重建，会话应保留）；改系统字体大小（Activity 会重建）→ 不应再自动导入同一批照片，恢复出来的编辑类路由应退回首页而不是空白编辑页。
- iOS：扩展最多接收 50 张（`NSExtensionActivationSupportsImageWithMaxCount`），多张时主 App 能收到全部文件名。
- iOS 补收：分享后立刻杀掉主 App（模拟拉起失败），再手动从桌面打开 → 应先补进工作台且不重复；连续补收超过 100 次后旧文件应被清理（App Group `SharedImports/` 不无限增长）。
- iOS 冷启动双事件：先分享 A（不点开）、再分享 B 拉起 App → A、B 两批都要进工作台（事件走 Channel，不再被 StateFlow 合并丢掉）。
- iOS 去重名单：分享导入 >100 张后重启/切前台，不应把已导入过的老照片重新弹出来（名单存 NSArray，不按条数截断）。
- iOS 消费后 ACK：分享后**在编辑页加载完成前**杀掉主 App（模拟入队后进程被杀）→ 重开应从 `SharedImports/` 补收同一批照片，而不是因为「已入队」被永久过滤；加载成功后的下一批分享事件应能接着投递（同一时刻只有一批在飞）。

### 5.6 撤销修改

- 原地修改后进入历史页，撤销该批次：时间、定位、相册排序恢复；原图被删后撤销要提示失效而不是崩溃。
- 多张照片撤销时让其中一张暂时不可写，确认其他照片撤销成功。重启后恢复该照片的写权限并重试，确认已撤销的照片未再次写入。
- 批量撤销在写回期间收到取消时，确认当前照片的写回结果进入历史、下一张未启动，重启后只需重试剩余照片。历史文件既有却无法读取时，撤销当前会话内的修改后仍应显示历史未落盘的告警。
- **只恢复改过的字段**：只改时间 → 撤销后相册日期/定位不变；只改定位 → 撤销后相册日期不变（iOS 尤其要测，之前会用 EXIF 时间覆盖 `PHAsset.creationDate`）。
- 批量保存中途返回/取消：已写完的照片仍在历史里，未写的照片留在选区，重试不会重复写已成功的照片。
- **计划+取消+重试**：按序递增批量时间 → 保存到第二张时取消 → 直接重试：剩余照片必须继续用原序号（不能从基准重新编号，与已写入的照片撞时间）。
- 纯重命名批次：当前撤销只回写元数据，文件名不会恢复（属已知边界，见 PROGRESS）。
- **克隆批次撤销只回写改过的标签**：克隆（含作者/Software）→ 保存后对同一张照片再改软件 → 撤销克隆批次：第二次改的软件必须保留，不能被克隆快照的旧值覆盖。
- **重命名后撤销**：开启「按拍摄时间重命名」保存（SAF 来源或会换 URI 的场景）→ 撤销该批次：恢复必须落到重命名后的新文件上成功，不能因旧 URI 失效而报错。
- 克隆中途未预期异常（如存储写满）：已写入的照片仍出现在历史批次里，界面提示具体原因；isProcessing 复位不卡死。
- 授权期间分享进来的照片：保存页触发「去系统设置授权」→ 授权回来后，排队中的分享照片应自动补进工作台。
- 选图取消后的分享队列：授权成功后重选窗口**直接返回（取消）**，授权期间排队的分享照片应立即补进工作台；重选成功时分享照片在加载完成后接管选区（设计为「分享优先」）。选择器宿主异常要提示「打开选图失败：原因」，不能报「读取照片失败（1 张）」。
- 撤销历史已持久化（`HistoryStore`，见 PROGRESS）：杀进程重开后历史页仍有记录；读取失败时会提示并把坏文件另存为 `*.corrupt-*`，不再当成空历史覆盖。

### 5.7 批量时间

- 统一设置：多选后每张写入同一时间；保存后相册按新时间排序。
- 相对偏移：用「提前 / 推后」方向 + 非负天/时/分/秒组合，分别试 `+1 天`、`-30 分钟`、`+90 秒`；0 偏移应被阻止提交。
- 按序递增：基准 + 每张 1 秒，保存后相册保持选中顺序；刻意跨午夜、跨月各跑一次，确认日期不串。
- 文件名提取：标准命名、截屏、`mmexport` / `wx_camera` 各测一张；不匹配的照片跳过且不写时间。
- 组合场景：先设「从文件名提取」，再对同一批照片勾选隐私清理或改位置；未匹配到时间的照片仍应执行其他修改，且结果里单独列出跳过项。
- 部分失败：人为让一张失败（如只读来源），确认重试只作用于失败项，不会把已成功照片的修改再写一遍；按序递增下重试不得与已成功照片撞时间（目标时间已冻结）。

### 5.8 主题三引擎（Miuix / Material 3 Expressive / COUI）

- 设置页逐一切换界面风格（Miuix / Material / COUI）、深浅模式、启用 Monet 颜色、动态颜色（开=动态取色 / 关=蓝色）、9 档色彩风格与 2 档色彩规范，重启后仍保持；确认 Material 下隐藏「启用 Monet 颜色」，Miuix/COUI 关闭 Monet 时隐藏下方三项。
- Material 模式逐屏检查：分段列表圆角与项间距、列表右侧主题色文字与垂直居中、下拉菜单跟随点击位置弹出与选中高亮、开关 ✓/× 与整行水波纹 + `VirtualKey` 震感、返回按钮圆底托（其余顶栏按钮无圆底）、编辑页顶栏固定不折叠、长列表两端边缘拉伸形变、内置选择器确认按钮对比度。
- COUI 模式逐屏检查：浅/深色顶栏凝光（含编辑页在内的可滚动页面随滚动渐显、查看器/首页保持固定凝光，且深色元素边缘无粗描边/灰带）、常规/Monet 动态/Monet 蓝色切换正常无闪退、卡片圆角/边距（16dp）、按钮/开关/复选框/下拉/数字选择器/对话框按钮栏。
- 顶栏毛玻璃开关：关闭后 COUI 顶栏与对话框应回退为纯色（不应出现透明顶栏把内容透出来）；Android 12 及以下也应回退纯色。
- COUI 2.3.0 升级回归：COUI 模式下设置页/长列表连续快速滚动时顶栏凝光随滚动渐显、滚动过程流畅且无透明底/重影；浅色与深色下打开/关闭弹窗与底部面板无崩溃。
- 启动首帧：系统浅色 + App 强制深色（以及反过来）冷启动，确认没有反色闪屏。
- 导航边界：COUI 模式下页面转场与预测性返回仍是 Miuix 动效（已知边界），只要不崩、不叠影即可。
- iOS：设置里切 COUI/COUI Monet 生效且重启保持；COUI 材质在 iOS 上若不可用应回退纯色，不闪不崩。

### 5.9 Release（R8）安装验证

R8 完整模式下裁错只在运行时暴露，装 release 包后至少过一遍：

1. 冷启动 → 首页，依次切 Miuix / Material / COUI 三种主题（首帧底色、配色桥接）。
2. 选图页 → 选图 → 编辑 → 原地保存 与 另存新图 各一次（导航路由序列化 + 写回链路）。
3. 编辑页五个弹窗：修改时间、地理位置、隐私清理、保存方式、原始 Tag。
4. COUI 数字滚轮：**触觉**反馈正常；点击音只在系统「触摸提示音」开启时才有声，勿据此判断裁包（见 LEARNINGS G17）。
5. 撤销 / 重做，以及从最近任务划掉后重新进入的恢复行为（`@Serializable` 路由状态）。
6. **中文 EXIF 写入**：改中文作者 / 软件 / XMP 后保存，回读必须是中文而不是 `?`（R8 会改名 `ExifInterface$ExifAttribute`，靠 proguard keep 规则保留反射通道，见 LEARNINGS G16）。
7. **批量授权**：一次选中约 100 张做「修改原图」，授权探测期间界面不能卡住（探测已移到 IO 线程）。

- 体积核对（同一台机器，`debug` 与 `release` 分开装会互相覆盖）：

```powershell
adb shell pm path com.fmyron.exifbox
adb shell dumpsys package com.fmyron.exifbox | Select-String -Pattern 'codePath|dexopt|compiler'
```

装完「设置 → 应用 → 存储」若显示 70 MB+，那是非 debuggable 包的 dex2oat 产物，不代表包变大（LEARNINGS G15）。

## 6. 真机回归矩阵（里程碑验收用）

1. 改时间后，系统相册、Google 相册/iCloud 同步后的排序与设备时区换算一致。
2. `ALL_METADATA` 后竖拍仍竖直，Display P3 / HDR 照片不发灰。
3. 修改原图后执行撤销，原时间、定位、排序完整恢复。
4. 100+ 张批量处理中途切后台，保活与失败明细正常（保活待实现）。
5. 从系统相册、微信等第三方 App 分享拉起，直接进入工作台并正确降级为「存为新图」。

## 7. 排障

| 现象 | 处理 |
| --- | --- |
| `Unsupported class file major version` / 编译 JDK 报错 | 确认 `java -version` 为 21+，IDE 的 Gradle JDK 也要对齐 |
| 单测报 `UnsupportedClassVersionError: class file version 65.0` | Gradle 跑在 JDK 17；把 `JAVA_HOME` 指向 JDK 21 后重跑 |
| 编译报 `Cannot inline bytecode built with JVM target 21 ... 17` | 模块 `jvmTarget` 没对齐 21，检查 `composeApp/build.gradle.kts` 的 `compilerOptions` |
| 首次构建卡在下载 | 检查网络/代理；不要修改 wrapper 的 distributionUrl 或仓库地址 |
| iOS 报找不到 `ComposeApp` 模块 | 先手动跑一次 `:composeApp:embedAndSignAppleFrameworkForXcode`，再检查 Xcode 的 `FRAMEWORK_SEARCH_PATHS` 指向 `composeApp/build/xcode-frameworks/...` |
| Share Extension 收不到图 | App Group 是否在两个 target 都开启且证书支持；URL Scheme 是否在 Info.plist；扩展是否误链接了 ComposeApp |
| Android 读不到 GPS | 运行时是否授予 `ACCESS_MEDIA_LOCATION`；只读来源无法拿原图 |
| `SecurityException` 写原图 | API 29 会走 `RecoverableSecurityException` 重试；API 30+ 必须先 `requestWritePermission`，用户取消后需重新发起 |
| 单测任务不存在 | `./gradlew :composeApp:tasks --all` 查实际任务名；本仓库预期为 `testAndroidHostTest` |
| wrapper 报 `Could not create parent directory for lock file` | `~/.gradle`（或 `GRADLE_USER_HOME` 指向的目录）不可写，常见于受限沙箱；改用可写目录或提升权限后重跑 |
| `xcodegen: command not found` | `brew install xcodegen`；生成的 `.xcodeproj` 不要提交 |

## 8. 依赖与工具链升级

1. 一次只升一个（Kotlin / Compose / AGP / Miuix 分开提交），先读 release notes。
2. Miuix 处于 rc 阶段，`WindowBottomSheet`、`NavDisplay`、`NumberPicker` 等 API 变动概率高，升级后逐屏点一遍。
3. 升级后完整跑：`clean` → `testAndroidHostTest` → `assembleDebug` → 双端真机核心路径（改时间 / 隐私清理 / 另存 / 撤销）。
4. 同步更新 [`AGENTS.md`](../AGENTS.md) 的技术栈表与本文件的环境要求。

## 9. 产物与发布

- 当前只有 Debug 构建，没有 release 签名、混淆与 CI 配置；不要擅自添加签名配置或提交密钥。
- iOS 仅本机构建，无 TestFlight/App Store 流程。
- 生成物（`build/`、`.gradle/`、`.kotlin/`、`*.apk`、`xcuserdata/`）已在 `.gitignore` 中，不要提交。

## 许可证资源与发布核对

根目录 `LICENSE`、`NOTICE`、`THIRD_PARTY_NOTICES.md` 与 `LICENSES/` 是许可信息的唯一来源。`syncLicenseResources` 在构建 Compose 资源时自动同步到两端，新增文本时同时更新 `LicensesScreen.kt` 的文件清单。升级运行时依赖时核对第三方声明，不能只依赖 POM 的许可字段。

- Android：`./gradlew :androidApp:dependencies --configuration releaseRuntimeClasspath`；检查实际 APK/AAB 中的 `files/licenses/`。
- iOS：在 macOS 上运行 `./gradlew :composeApp:dependencies`，核对 iosArm64 的解析依赖，并检查最终 App bundle（包括 `compose-resources`）是否包含许可文件及原生组件声明。
- 双平台：断网打开「设置 → 关于 → 开源许可证」，核查完整许可文本、失败提示、返回手势、深浅色与三套 UI 引擎。
