plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "com.jamesashley.ouija.kit"
    compileSdk = 35
    defaultConfig { minSdk = 35 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions { jvmTarget = "11" }
    buildFeatures { compose = true }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    api(libs.androidx.core.ktx)
    api(platform(libs.spatial.bom))
    api(libs.spatial.core)
    api(libs.spatial.ui.platform)
    api(libs.spatial.ui.foundation)
    api(libs.spatial.ui.design)
    api(libs.spatial.ui.sense)
    api(libs.spatial.ui.tracking)
    api(libs.androidx.annotation)
    api(libs.androidx.appcompat)
    testImplementation(libs.junit)
}

configurations.all {
    resolutionStrategy {
        exclude("androidx.compose.ui", "ui")
        exclude("androidx.compose.ui", "ui-graphics")
        exclude("androidx.compose.ui", "ui-text")
        exclude("androidx.compose.foundation", "foundation")
    }
}
