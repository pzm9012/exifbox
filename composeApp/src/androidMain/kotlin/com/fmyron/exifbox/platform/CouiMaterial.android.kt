package com.fmyron.exifbox.platform

import android.os.Build
import io.github.suqi8.coui.kmp.blur.isRuntimeShaderSupported

/**
 * API 33+ 且 RuntimeShader 可用时才启用 COUI 材质；低版本回退纯色顶栏/对话框。
 * `coui-blur` 的 minSdk 是 33，这里必须先判断 SDK 再调用它的能力查询。
 */
actual fun isCouiMaterialSupported(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && isRuntimeShaderSupported()
