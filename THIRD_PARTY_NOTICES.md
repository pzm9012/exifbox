# 第三方许可声明 / Third-party notices

ExifBox 自身使用 Apache License 2.0；第三方代码与资源仍受各自原始许可约束。
ExifBox is licensed under Apache-2.0. Third-party components remain subject to their respective licenses.

## 直接运行时依赖 / Direct runtime dependencies

版本依据 `gradle/libs.versions.toml`（2026-12-22）。下列条目按上游项目合并模块；不将工具链插件、测试依赖或系统自带 API 当作应用随包分发的第三方组件。

| 组件 / Component | 版本 / Version | 许可证 / License | 上游 / Upstream |
| --- | --- | --- | --- |
| Kotlin standard library | 2.5.0 | Apache-2.0 | [Kotlin](https://github.com/JetBrains/kotlin/tree/v2.5.0) |
| Compose Multiplatform (runtime, foundation, UI, Material 3, resources) | 1.13.0 | Apache-2.0 | [Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform/tree/v1.13.0), [Compose Multiplatform Core](https://github.com/JetBrains/compose-multiplatform-core) |
| kotlinx.coroutines | 1.10.2 | Apache-2.0 | [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines/tree/1.10.2) |
| kotlinx.serialization (core, JSON) | 1.13.0 | Apache-2.0 | [kotlinx.serialization](https://github.com/Kotlin/kotlinx.serialization/tree/v1.13.0) |
| Miuix (UI, preference, icons-symbol, squircle, nav, blur) | 0.9.5-rc06 | Apache-2.0 | [Miuix](https://github.com/compose-miuix-ui/miuix/tree/v0.9.5-rc06) |
| COUI (UI, preference, blur) | 2.3.0 | Apache-2.0 | [COUI](https://github.com/suqi8/coui/tree/v2.3.0) |
| MaterialKolor (material-color-utilities) | 6.1.0 | MIT; upstream material-color-utilities source notices remain applicable | [MaterialKolor](https://github.com/jordond/MaterialKolor/tree/6.1.0) |
| AndroidX Activity Compose | 1.13.0 | Apache-2.0 | [AndroidX](https://github.com/androidx/androidx) |
| AndroidX ExifInterface | 1.4.1 | Apache-2.0 | [AndroidX](https://github.com/androidx/androidx) |
| Coil Compose | 3.6.3 | Apache-2.0 | [Coil](https://github.com/coil-kt/coil/tree/3.6.3) |

### 已确认的上游版权声明 / Upstream attributions

- Compose Multiplatform: Copyright 2020-2021 JetBrains s.r.o. and and respective authors and developers.
- kotlinx.coroutines: Copyright 2000-2020 JetBrains s.r.o. and Kotlin Programming Language contributors.
- Miuix: Copyright 2025, compose-miuix-ui contributors.
- COUI: Copyright 2025, compose-coui-ui contributors.
- MaterialKolor: Copyright (c) 2026 Jordon de Hoog.
- Coil: Copyright 2026 Coil Contributors.

Apache-2.0 全文 / Full text: [LICENSE](LICENSE).
MaterialKolor 原始 MIT 许可 / Original MIT license: [LICENSES/MaterialKolor-MIT.txt](LICENSES/MaterialKolor-MIT.txt).

## 原生与传递依赖 / Native and transitive dependencies

Compose iOS 使用 Skiko/Skia。先收录上游 [Skiko](https://github.com/JetBrains/skiko) Apache-2.0 及 [Skia](https://github.com/google/skia) BSD-3-Clause 许可；实际解析版本、原生二进制中其他第三方组件与专用声明仍需以 Release 构建产物核验。Skiko 上游 NOTICE：本项目含源自 Android Open Source Project 的 Apache-2.0 代码（https://android.googlesource.com/platform/frameworks/base）。

Skia 原始许可 / Original BSD-3-Clause license: [LICENSES/Skia-BSD-3-Clause.txt](LICENSES/Skia-BSD-3-Clause.txt).

## 发布前核对 / Release checklist

本文件是基于当前直接依赖及上游源代码的初始声明，不是完整的二进制许可审计。正式发布前：

- 解析 Android Release runtime classpath 与 iOS device framework 的实际依赖树，并核对每个实际随包组件的版本、LICENSE、NOTICE 与版权声明。
- 核查原生库（包括 Skia 的第三方组件）、图标、字体及复制、改写的第三方源码/资源；保留附加许可与修改声明。
- 许可证资源应随 APK/AAB 和 iOS 应用分发，且可以离线查看；依赖调整时同步更新声明，不仅提供外部链接。
- 检查最终发布产物内许可文件确实存在；不因 R8、资源裁剪或链接阶段而被删除。
