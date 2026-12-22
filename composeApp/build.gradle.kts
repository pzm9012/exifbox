plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    android {
        namespace = "com.fmyron.exifbox.shared"
        buildToolsVersion = "37.0.0"
        compileSdk {
            version = release(37) {
                minorApiLevel = 2
            }
        }
        minSdk = 26
        androidResources.enable = true
        withHostTest {}
        compilerOptions {
            // Compose / Miuix 1.13 的产物以 JVM 21 字节码编译，目标不一致会在内联时失败
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
        }
    }

    listOf(
        iosArm64(),
        iosSimulatorArm64(),
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
            implementation(libs.compose.resources)
            implementation(libs.compose.material3)
            implementation(libs.material.color.utilities)
            implementation(libs.kotlinx.coroutines.core)
            // 路由/模型用了 @Serializable：显式声明，别依赖 miuix-nav 的传递依赖
            implementation(libs.kotlinx.serialization.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.miuix.ui)
            implementation(libs.miuix.preference)
            implementation(libs.miuix.icons.symbol)
            implementation(libs.miuix.squircle)
            implementation(libs.miuix.nav)
            implementation(libs.miuix.blur)
            implementation(libs.coui.ui)
            implementation(libs.coui.preference)
            // COUI 17 的材质层（顶栏凝光、对话框/弹层毛玻璃）在独立模块里
            implementation(libs.coui.blur)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        androidMain.dependencies {
            // Coil 仅 Android 缩略图使用（iOS 走 PHImageManager），留在平台源集
            implementation(libs.coil.compose)
            implementation(libs.androidx.exifinterface)
        }
    }

    // 非 macOS 主机上 Apple target 被忽略，KGP 不会生成 cinterop 元数据索引；
    // Android Studio Sync 读取这些文件时会抛 FileNotFoundException。
    // 这里补空占位（仅当文件不存在），macOS 上仍由 transform*CInteropDependenciesMetadata 写入真实内容。
    if (!System.getProperty("os.name").startsWith("Mac")) {
        afterEvaluate {
            val cinteropMetadataDir = rootProject.layout.projectDirectory
                .dir(".kotlin/metadata/kotlinTransformedCInteropMetadataLibraries")
                .asFile
            if (!cinteropMetadataDir.exists()) {
                cinteropMetadataDir.mkdirs()
            }
            // 缺少 cinterop 元数据的 source set（与 transform 任务的输出命名一致）
            listOf("appleMain", "appleTest", "iosMain", "iosTest", "nativeMain", "nativeTest")
                .forEach { sourceSetName ->
                    val jsonFile = File(
                        cinteropMetadataDir,
                        ".${project.name}-$sourceSetName.cinteropLibraries.json",
                    )
                    if (!jsonFile.exists()) {
                        jsonFile.writeText("[]\n")
                    }
                }
        }
    }
}


// 根目录许可文件是唯一事实源，构建时复制到双平台 Compose 资源。
val licenseResourceDirectory = layout.buildDirectory.dir("generated/licenseResources")
val syncLicenseResources by tasks.registering(Sync::class) {
    from(layout.projectDirectory.dir("src/commonMain/composeResources"))
    from(rootProject.files("LICENSE", "NOTICE", "THIRD_PARTY_NOTICES.md")) {
        into("files/licenses")
    }
    from(rootProject.layout.projectDirectory.dir("LICENSES")) {
        into("files/licenses")
    }
    into(licenseResourceDirectory)
}

compose.resources {
    packageOfResClass = "com.fmyron.exifbox.resources"
    customDirectory(
        sourceSetName = "commonMain",
        directoryProvider = syncLicenseResources.map { licenseResourceDirectory.get() },
    )
}
