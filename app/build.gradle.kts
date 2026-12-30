plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "dev.galaxy.toolbox"
    compileSdk = 37
    defaultConfig {
        applicationId = "dev.galaxy.toolbox"
        minSdk = 26
        targetSdk = 36
        versionCode = 23
        versionName = "0.7.8"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildFeatures { compose = true; aidl = true }
    // The languages of the app. Without this, the libraries bring their own texts in 80 more.
    androidResources { localeFilters += listOf("en", "zh-rTW", "zh-rCN") }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Opt in only for local upgrades of the existing debug-signed installation.
            // Normal release builds remain unsigned until a production signing config is supplied.
            if (providers.gradleProperty("galaxyBox.localCompatibleSigning").orNull == "true") {
                signingConfig = signingConfigs.getByName("debug")
            }
        }
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
            // One process runs every test and keeps several versions of Android loaded. The default of 512 MB is not enough for that.
            it.maxHeapSize = "2g"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}
// These are the versions that are really in the app; AppPackageTest fails when another library raises one of them.
// A Compose BOM would name older ones: Miuix 0.9.4 and Backdrop 2.0.1 need Compose 1.12, and Miuix takes the
// alpha of Material 3 with it. Who asks for which version:
// ./gradlew :app:dependencyInsight --dependency material3 --configuration releaseRuntimeClasspath
val compose = "1.12.1"
dependencies {
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.window:window:1.5.0")
    implementation("androidx.compose.foundation:foundation:$compose")
    implementation("androidx.compose.material3:material3:1.5.0-alpha22")
    // Android-only variants recommended by the upstream MIUIX project; keep versions pinned.
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.4")
    implementation("top.yukonga.miuix.kmp:miuix-preference-android:0.9.4")
    implementation("top.yukonga.miuix.kmp:miuix-squircle-android:0.9.4")
    implementation("top.yukonga.miuix.kmp:miuix-icons-android:0.9.4")
    implementation("androidx.compose.ui:ui-tooling-preview:$compose")
    // Backdrop stays pinned independently of the MIUIX/Compose toolchain.
    implementation("io.github.kyant0:backdrop:2.0.1")
    implementation("com.caverock:androidsvg-aar:1.4")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    debugImplementation("androidx.compose.ui:ui-tooling:$compose")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.0")
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.compose.ui:ui-test-junit4:$compose")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4:$compose")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    debugImplementation("androidx.compose.ui:ui-test-manifest:$compose")
    constraints {
        // Miuix and Backdrop take Compose through these modules of JetBrains, which have to name the same version.
        implementation("org.jetbrains.compose.foundation:foundation:$compose")
    }
}
