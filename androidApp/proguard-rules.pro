# ExifBox release 混淆规则（R8）
#
# release 开启 isMinifyEnabled + isShrinkResources：既缩小 APK，也缩小安装时 dex2oat
# 生成的 odex/vdex/art（Android 的「应用大小」= APK + AOT 产物 + 解压出的 so）。
#
# 本工程的序列化路径不能在 R8 下被裁：miuix-nav 的 @Serializable 路由、领域模型的
# 状态保存都通过 kotlinx.serialization 生成的 Companion.serializer() 取序列化器，
# 规则缺失会在运行时抛 SerializationException（编译期不报错）。

-keepattributes *Annotation*, InnerClasses, Signature, Exceptions
-keepattributes RuntimeVisibleAnnotations, AnnotationDefault

# --- kotlinx.serialization（官方推荐规则） ---------------------------------
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}

-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}

-if @kotlinx.serialization.Serializable class ** {
    public static ** INSTANCE;
}
-keepclassmembers class <1> {
    public static <1> INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}

# 生成出来的序列化器：descriptor / serialize / deserialize / childSerializers 都不能裁
-keepclassmembers class **$$serializer { *; }

# --- 本项目 ----------------------------------------------------------------
# 领域模型、持久化历史模型与平台契约含 @Serializable 类型，且被反射式的 serializer() 查找
-keep class com.fmyron.exifbox.domain.** { *; }
-keep class com.fmyron.exifbox.ui.workbench.HistoryBatchSummary { *; }
# 导航路由（sealed interface + 各分支）按类型取序列化器
-keep class com.fmyron.exifbox.app.EditorRoute { *; }
-keep class com.fmyron.exifbox.app.EditorRoute$* { *; }

# --- 第三方 ----------------------------------------------------------------
# androidx.exifinterface：AndroidExifRepository 用反射按 UTF-8 字节写中文（作者/软件/XMP）。
# R8 默认会把 ExifAttribute 与两个字段改名（mapping.txt 里是 zl0 / f / t），反射找不到目标后
# 中文会被 androidx 按 ASCII 写成 `?`（只报警告、不崩溃），因此必须显式保留。
-keep class androidx.exifinterface.media.ExifInterface$ExifAttribute { *; }
-keepclassmembers class androidx.exifinterface.media.ExifInterface {
    *** mAttributes;
    *** mXmpFromSeparateMarker;
}

# Compose / Coil / androidx 自带 consumer rules；material-color-utilities 是纯 Java 无反射。
-dontwarn kotlinx.serialization.**
-dontnote kotlinx.serialization.**

# COUI 数字滚轮的点击音：NumberPickerClickSound 是 private object，内部用 SoundPool 在后台线程
# 加载 raw 资源；R8 完整模式把它合并/裁掉后点击变静音（不崩溃），因此显式保留。
-keep class io.github.suqi8.coui.kmp.basic.NumberPickerClickSound { *; }

# coui-ui 内置的 colorsFromSeed 引用 material-kolor 的 com.materialkolor.scheme.DynamicScheme，
# 而本工程刻意不引入 material-kolor（与 material-color-utilities 6.1.0 的 ABI 冲突，见 LEARNINGS G8），
# 也从不调用 colorsFromSeed（COUI 配色由 CouiThemeController 的 lightColors/darkColors 注入）。
# 因此这里只要让 R8 不把"缺类"当错误即可，不会产生运行时 NoClassDefFoundError。
-dontwarn com.materialkolor.scheme.**
