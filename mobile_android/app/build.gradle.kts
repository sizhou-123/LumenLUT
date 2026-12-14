plugins {
    alias(libs.plugins.paparazzi)
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}
android {
    namespace = "studio.sonylut.android"
    compileSdk = 34
    ndkVersion = "28.2.13676358"
    if (System.getProperty("os.name").contains("Windows", ignoreCase = true)) {
        val localNdk = File("E:/song lutstudio/m1-work/android-ndk-r28c")
        if (localNdk.isDirectory) {
            ndkPath = localNdk.absolutePath
        }
    }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }
    defaultConfig {
        applicationId = "studio.sonylut.android"
        minSdk = 29
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        targetSdk = 34
        versionCode = 27
        versionName = "0.8.2"
        val requestedAbis = (findProperty("abiFilter") as String?)
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()
        ndk {
            abiFilters += if (requestedAbis.isNotEmpty()) requestedAbis else listOf("arm64-v8a", "x86_64")
        }
    }
    buildFeatures { compose = true }
    val excludeBundledLuts = (findProperty("excludeBundledLuts") as String?)?.toBooleanStrictOrNull() == true
    if (excludeBundledLuts) {
        androidResources {
            ignoreAssetsPattern = "!.svn:!.git:!.ds_store:!*.scc:.*:!CVS:!thumbs.db:!picasa.ini:!*~:!<dir>bundled-luts:!*.cube:!index.tsv"
        }
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    testImplementation(libs.junit)
    implementation(libs.exif)
    androidTestImplementation(libs.android.test.junit)
    androidTestImplementation(libs.android.test.runner)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

