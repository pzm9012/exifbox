package com.fmyron.exifbox.platform

import io.github.suqi8.coui.kmp.blur.isRuntimeShaderSupported

/**
 * iOS 没有 Android RuntimeShader 的等价能力时，coui-blur 会返回 false，
 * 此时顶栏/对话框自动回退纯色，不影响主流程。
 */
actual fun isCouiMaterialSupported(): Boolean = isRuntimeShaderSupported()
