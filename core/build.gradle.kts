// The game rules, script and save model. Plain Kotlin: no Android, no Spatial SDK.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) }
}

dependencies {
    testImplementation(libs.junit)
}

// The tests read the lessons: a changed lesson has to run them again.
tasks.test { inputs.dir("../app/src/main/assets/script") }
