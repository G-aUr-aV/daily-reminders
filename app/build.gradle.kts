import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}
android {
    namespace = "dev.gaurav.dailyrhythm"
    compileSdk = 36
    buildToolsVersion = "36.0.0"
    defaultConfig {
        applicationId = "dev.gaurav.dailyrhythm"
        minSdk = 26
        targetSdk = 36
        versionCode = 25
        versionName = "1.3.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    signingConfigs {
        create("reviewDevelopment") {
            // No fallback to the machine's debug key. Packaging requires explicit credentials.
            val keyPath = providers.environmentVariable("DAILY_RHYTHM_KEYSTORE").orNull
            if (keyPath != null) storeFile = file(keyPath)
            storePassword = providers.environmentVariable("DAILY_RHYTHM_STORE_PASSWORD").orNull
            keyAlias = providers.environmentVariable("DAILY_RHYTHM_KEY_ALIAS").orNull
            keyPassword = providers.environmentVariable("DAILY_RHYTHM_KEY_PASSWORD").orNull
        }
    }
    buildTypes {
        create("hardened") {
            initWith(getByName("release"))
            isDebuggable = false
            isJniDebuggable = false
            isMinifyEnabled = false
            isShrinkResources = false
            // Fresh-install DEVELOPMENT identity, not production trust or upgrade continuity.
            signingConfig = signingConfigs.getByName("reviewDevelopment")
            matchingFallbacks += listOf("release")
        }
    }
    testBuildType = "hardened"
    buildFeatures { compose = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    testOptions { unitTests.isIncludeAndroidResources = true }
    lint { abortOnError = true; checkReleaseBuilds = true }
}
// AGP resolves lint separately from both the plugin and app classpaths.
val lintToolSecurity = configurations.dependencyScope("lintToolSecurity")
configurations.named("androidLintTool") {
    extendsFrom(lintToolSecurity.get())
}
dependencies {
    add(lintToolSecurity.name, platform("org.bouncycastle:bc-jdk18on-bom:1.85"))
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    // Room, Robolectric and lint resolve Guava on separate classpaths.
    constraints {
        add("ksp", "com.google.guava:guava:33.7.2-jre") {
            because("GHSA-xxph-c9ww-hj94")
        }
        testImplementation("com.google.guava:guava:33.7.2-jre") {
            because("GHSA-xxph-c9ww-hj94")
        }
        androidTestImplementation("com.google.guava:guava:33.7.2-android") {
            because("Android test lint resolves Guava through Compose test stubs and Truth (GHSA-xxph-c9ww-hj94)")
        }
        add(lintToolSecurity.name, "com.google.guava:guava:33.7.2-jre") {
            because("GHSA-xxph-c9ww-hj94")
        }
        add(lintToolSecurity.name, "org.apache.commons:commons-lang3:3.18.0") {
            because("GHSA-j288-q9x7-2f5v")
        }
        add(lintToolSecurity.name, "org.apache.httpcomponents:httpclient:4.5.14") {
            because("GHSA-7r82-7xv7-xcpj")
        }
        testImplementation("org.bouncycastle:bcprov-jdk18on:1.85") {
            because("GHSA-qp49-qgx5-5m26 and GHSA-9pwp-9qqc-pr26")
        }
    }
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
}

// Full allowlist/component/backup checks run against the packaged APK, not only source manifests.
tasks.register<Exec>("verifyHardenedApk") {
    dependsOn("assembleHardened")
    commandLine(
        providers.gradleProperty("verifierPython").getOrElse("python3"),
        rootProject.file("tools/verify_apk.py").absolutePath,
        "--apk", layout.buildDirectory.file("outputs/apk/hardened/app-hardened.apk").get().asFile.absolutePath,
        "--sdk", androidComponents.sdkComponents.sdkDirectory.get().asFile.absolutePath,
        "--output-dir", layout.buildDirectory.dir("reports/offline-verification").get().asFile.absolutePath
    )
}
tasks.named("check") { dependsOn("verifyHardenedApk") }

tasks.register("writeHardenedDependencyInventory") {
    doLast {
        val artifacts = configurations.getByName("hardenedRuntimeClasspath").resolvedConfiguration.resolvedArtifacts
        val output = layout.buildDirectory.file("reports/hardened-runtime-artifacts.tsv").get().asFile
        output.parentFile.mkdirs()
        output.writeText("coordinate\tfile\tsha256\n" + artifacts.sortedBy { it.moduleVersion.id.toString() }.joinToString("\n") {
            val digest = MessageDigest.getInstance("SHA-256").digest(it.file.readBytes()).joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
            "${it.moduleVersion.id}\t${it.file.name}\t$digest"
        } + "\n")
    }
}

ksp { arg("room.schemaLocation", file("schemas").path) }
