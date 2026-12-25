plugins {
    alias(libs.plugins.android.library)
}

val rustJni = layout.buildDirectory.dir("generated/rustJniLibs")
val buildRust = tasks.register<Exec>("buildRust") {
    workingDir(rootProject.file("native"))
    inputs.files(fileTree(rootProject.file("native")) { include("src/**", "Cargo.toml", "Cargo.lock") })
    inputs.file(rootProject.file("rust-toolchain.toml"))
    outputs.dir(rustJni)
    commandLine("cargo", "ndk", "-t", "arm64-v8a", "--platform", "29", "-o",
        rustJni.get().asFile.absolutePath, "build", "--release", "--locked")
}

android {
    namespace = "io.github.qingying.data"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }
    buildToolsVersion = "37.0.0"
    ndkVersion = providers.environmentVariable("ANDROID_NDK_VERSION").orElse("28.2.13676358").get()
    providers.environmentVariable("ANDROID_NDK_HOME").orNull?.let { ndkPath = it }
    defaultConfig { minSdk = 29 }
    sourceSets["main"].jniLibs.srcDir(rustJni.get().asFile)
}

tasks.named("preBuild") { dependsOn(buildRust) }

dependencies {
    api(project(":core:domain"))
    api(libs.media3.exoplayer)
    api(libs.media3.ui)
    api(libs.media3.database)
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
}
