plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

dependencies {
    implementation(projects.composeApp)
    implementation(libs.androidx.activity.compose)
}

android {
    namespace = "com.fmyron.exifbox"
    buildFeatures {
        buildConfig = true
    }
    buildToolsVersion = "37.0.0"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.fmyron.exifbox"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }

    compileOptions {
        // 与 composeApp 的 jvmTarget=21 保持一致，需用 JDK 21 构建
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildTypes {
        release {
            // 体积：未混淆时 dex 约 38MB，安装时还要被 dex2oat AOT 编译成 odex/vdex/art，
            // 系统「存储占用」会到 70MB+（详见 docs/LEARNINGS.md G15）。开 R8 同时缩小 APK 与 AOT 产物。
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }
}
