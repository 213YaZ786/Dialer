plugins {
    // AGP 9 compiles Kotlin itself (built-in Kotlin), so no kotlin-android here.
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    // Screens drawn on the JVM and compared, as SMS's and Contacts' app/build.gradle.kts (roborazzi plugin).
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "com.yaz.dialer"
    // 37 because Compose compiles against it, and the phone app follows the
    // newest platform rules for calls, notifications and permissions. Compose 1.13 and Material 3 1.5 need
    // API 37.1 or newer: AGP 9's compileSdk spec with its minor level, as Frontr's app/build.gradle.kts.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.yaz.dialer"
        minSdk = 31
        targetSdk = 37
        versionCode = 20261212
        versionName = "2026.12.12"
    }

    signingConfigs {
        create("release") {
            val storeFilePath = providers.gradleProperty("dialer.storeFile").orNull
            if (storeFilePath != null) {
                storeFile = file(storeFilePath)
                storePassword = providers.gradleProperty("dialer.storePassword").orNull
                keyAlias = providers.gradleProperty("dialer.keyAlias").orNull
                keyPassword = providers.gradleProperty("dialer.keyPassword").orNull
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            // Only attached when the signing properties are supplied, so a
            // local build without a keystore still produces an unsigned APK.
            if (providers.gradleProperty("dialer.storeFile").isPresent) {
                signingConfig = signingConfigs.getByName("release")
            }
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // The phone kit's tests and the screens run on the JVM with Robolectric, the screens compared by Roborazzi
    // (its README's setup), as SMS's, Frontr's and Contacts' app/build.gradle.kts (testOptions); Robolectric's
    // https://robolectric.org/getting-started/ for the JDK 17+ opens.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
            all {
                it.systemProperties["robolectric.pixelCopyRenderMode"] = "hardware"
                it.maxHeapSize = "4096m"
                it.jvmArgs(
                    "--add-opens=java.base/java.lang=ALL-UNNAMED",
                    "--add-opens=java.base/java.util=ALL-UNNAMED",
                    "--add-opens=java.base/java.io=ALL-UNNAMED",
                    "--add-opens=java.base/java.net=ALL-UNNAMED",
                    "--add-opens=java.base/java.security=ALL-UNNAMED",
                    "--add-opens=java.base/java.text=ALL-UNNAMED",
                    "--add-opens=java.base/jdk.internal.access=ALL-UNNAMED",
                    "--add-opens=java.desktop/java.awt.font=ALL-UNNAMED",
                    "--add-opens=jdk.compiler/com.sun.tools.javac.api=ALL-UNNAMED"
                )
            }
        }
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/INDEX.LIST",
            "/META-INF/DEPENDENCIES"
        )
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.graphics.shapes)
    implementation(libs.androidx.navigation.compose)
    // The theme's custom colours (ui/theme/CustomColors.kt) harmonized with its primary and toned by Hct: MaterialKolor, MIT.
    // https://raw.githubusercontent.com/jordond/MaterialKolor/main/README.md#Setup
    implementation(libs.materialkolor.utilities)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.koin.android)
    implementation(libs.koin.compose)
    // Where a number is from and the time there, offline: Google's libphonenumber
    // and its geocoder (Apache-2.0), with their own data, no network.
    implementation("com.googlecode.libphonenumber:libphonenumber:9.0.42")
    implementation("com.googlecode.libphonenumber:geocoder:3.42")
    // A video call's screen effects (the shared ScreenEffect): Google's Noto animated emoji.
    implementation("com.airbnb.android:lottie-compose:6.7.1")

    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation("androidx.test.ext:junit:1.3.0")
    // The screens' pictures, as SMS's, Frontr's and Contacts' dependencies.
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
