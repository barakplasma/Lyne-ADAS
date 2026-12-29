plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

val contract = tasks.register<Sync>("copyDetectorContract") {
    from("../app/src/main/java/com/lyne/adas/l1/inference") {
        include("Detector.kt", "CameraFrame.kt", "DetectionResult.kt")
    }
    into(layout.buildDirectory.dir("generated/contract"))
}
android {
    namespace = "com.lyne.adas.lab"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.lyne.adas.lab"
        minSdk = 33
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"
        ndk { abiFilters += "arm64-v8a" }
    }
    sourceSets["main"].java.srcDir(layout.buildDirectory.dir("generated/contract"))
    androidResources.ignoreAssetsPattern = if (providers.gradleProperty("withInt8").isPresent) {
        "*.part"
    } else {
        "yolo26n_w8a8.tflite:*.part"
    }
    androidResources { noCompress += "tflite" }
    // MediaPipe loads the dispatch library by filesystem path.
    packaging.jniLibs.useLegacyPackaging = true
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("io.sentry:sentry-android-ndk:8.69.1")
    testImplementation(libs.junit)
    implementation("androidx.activity:activity:${libs.versions.activityCompose.get()}")
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation("com.google.mediapipe:tasks-vision:1.5.0")
    implementation("com.google.ai.edge.litert:litert:2.5.0")
    implementation("com.google.ai.edge.litert:litert-npu-runtime-google-tensor:2.5.0")
}
tasks.named("preBuild") { dependsOn(contract) }

// LiteRT 2.5 ships Kotlin 2.4 metadata. The lab only calls its Java Interpreter
// API. Keep the existing app compiler and scope the compatibility flag here.
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions.freeCompilerArgs.add("-Xskip-metadata-version-check")
}
