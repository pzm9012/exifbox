package com.fmyron.exifbox.platform

/**
 * COUI 17 材质（凝光顶栏 / 对话框材质描边）在当前设备是否可用。
 *
 * `coui-blur` 的 AAR 声明 minSdk 33，本应用 minSdk 26：低版本必须由这里守卫，
 * 绝不能直接调用它的 RuntimeShader 相关 API（否则类加载/方法解析会抛错）。
 */
expect fun isCouiMaterialSupported(): Boolean
