import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose)
    alias(libs.plugins.serialization)
}

// Only on the computer that signs releases; the file and the key are never in this repository.
val signing = rootProject.file("keystore.properties").takeIf { it.exists() }
    ?.let { file -> Properties().apply { file.inputStream().use(::load) } }

// The server and the account page of the builds that are not the real app. A server of your own, never the real one. As it stands: the computer
// the emulator runs on. Nothing opens the account page now, so nothing has to run on its port.
val testApi = providers.gradleProperty("beebeeb.test.api").getOrElse("http://10.0.2.2:3001")
val testAccount = providers.gradleProperty("beebeeb.test.account").getOrElse("http://localhost:5176")

android {
    namespace = "io.beebeeb.twofa"
    compileSdk { version = release(37) { minorApiLevel = 1 } }   // Compose 1.13 asks for 37.1

    defaultConfig {
        applicationId = "io.beebeeb.twofa"
        minSdk = 28
        targetSdk = 36
        versionCode = 6
        versionName = "1.4.0"
        manifestPlaceholders["appLabel"] = "Beebeeb 2FA"
        // The web app: the links in our emails and QR codes.
        manifestPlaceholders["accountLinkHost"] = "app.beebeeb.io"
        // The address `beebeeb-twofa://signin`, which the account package asks for. The same text as the id in AccountGate.
        manifestPlaceholders["beebeebProduct"] = "twofa"
        buildConfigField("String", "API_ORIGIN", "\"https://api.beebeeb.io\"")
        // The account page in the browser. Signing in is in the app, so nothing opens it; AccountGate only looks whether it is on this computer.
        buildConfigField("String", "ACCOUNT_ORIGIN", "\"https://account.beebeeb.io\"")
        // The three core is built for. JNA and AndroidX bring more, and Android would pick one of those without core in it.
        ndk { abiFilters += setOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    signingConfigs {
        if (signing != null) {
            create("release") {
                storeFile = rootProject.file(signing.getProperty("storeFile"))
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        // The release, beside the real app on one phone. Gradle allows no build type whose name starts with "test".
        // Never our own key: apps with the same key hand each other the sign-in, and this one talks to another server.
        create("trial") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            applicationIdSuffix = ".test"
            versionNameSuffix = "-test"
            signingConfig = signingConfigs.getByName("debug")
            manifestPlaceholders["appLabel"] = "2FA test"
            // The links of the real account belong to the real app.
            manifestPlaceholders["accountLinkHost"] = "localhost"
            buildConfigField("String", "API_ORIGIN", "\"$testApi\"")
            buildConfigField("String", "ACCOUNT_ORIGIN", "\"$testAccount\"")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            manifestPlaceholders["appLabel"] = "2FA debug"
            manifestPlaceholders["accountLinkHost"] = "localhost"
            buildConfigField("String", "API_ORIGIN", "\"$testApi\"")
            buildConfigField("String", "ACCOUNT_ORIGIN", "\"$testAccount\"")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += setOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/LICENSE*", "META-INF/NOTICE*", "DebugProbesKt.bin")
    }

    lint {
        checkReleaseBuilds = true
        abortOnError = true
        // The app posts no notifications. The account package can, for apps that ask it to.
        disable += "NotificationPermission"
        // The home screen draws the widgets, and it knows only Android's own names.
        disable += "UseAppTint"
    }
}

composeCompiler {
    stabilityConfigurationFiles.add(project.layout.projectDirectory.file("compose-stability.conf"))
}

dependencies {
    // The look, and everything around the account. `account` also brings core's functions (uniffi.beebeeb_uniffi) and coroutines.
    implementation(libs.kit)
    implementation(libs.account)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.preview)
    debugImplementation(libs.compose.tooling)
    implementation(libs.activity.compose)
    implementation(libs.navigation.compose)
    implementation(libs.serialization.core)
    implementation(libs.lifecycle.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.process)
    implementation(libs.fragment)
    implementation(libs.core.ktx)
    implementation(libs.datastore.preferences)

    // The scanner. No Google Play services: the QR code is read by ZXing, on the phone.
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.compose)
    implementation(libs.zxing)
}
