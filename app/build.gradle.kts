import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
// An opt-in APK for UI acceptance. It cannot replace any installed production or older preview APK.
val uiPreview = providers.gradleProperty("leafreaderUiPreview").map(String::toBoolean).orElse(false)
val ordinaryWebBookPreview = providers.gradleProperty("ordinaryWebBookPreview").orNull == "true"
val isolatedUpgradeTest = providers.gradleProperty("isolatedUpgradeTest").orNull == "true"
require(!ordinaryWebBookPreview || ((uiPreview.get() || isolatedUpgradeTest) && providers.gradleProperty("experimentalWebBook").orNull == "true"))
val robolectricSdk by configurations.creating
val robolectricCompileSdk by configurations.creating
android {
    namespace = "app.leafreader"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    defaultConfig {
        applicationId = "app.leafreader"
        manifestPlaceholders["leafreaderApplication"] = "android.app.Application"
        minSdk = 26
        targetSdk = 35
        versionCode = 1200
        versionName = "1.2.0-dev"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["leafreaderLabel"] = "栖页"
    }
    buildTypes {
        getByName("release") { isDebuggable = false }
        getByName("debug") {
            if (ordinaryWebBookPreview) manifestPlaceholders["leafreaderApplication"] = "app.leafreader.data.DeclarativeWebBookPreviewApplication"
            if (uiPreview.get()) {
                applicationIdSuffix = ".uipreview"
                versionNameSuffix = "-ui-preview.1"
                manifestPlaceholders["leafreaderLabel"] = "栖页·界面测试"
            }
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17; isCoreLibraryDesugaringEnabled = true }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}
dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.1.5")
    robolectricSdk("org.robolectric:android-all-instrumented:14-robolectric-10818077-i7")
    robolectricCompileSdk("org.robolectric:android-all-instrumented:15-robolectric-12650502-i7")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jsoup:jsoup:1.18.3")
    implementation(project(":legado-core"))
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.re2j:re2j:1.9")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("com.squareup.okhttp3:okhttp-tls:4.12.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
val prepareRobolectricSdk by tasks.registering(Sync::class) {
    from(robolectricSdk, robolectricCompileSdk)
    into(layout.buildDirectory.dir("robolectric-sdk"))
}
tasks.withType<Test>().configureEach {
    // Let Gradle fetch the fixed SDK through its normal repositories and cache.
    // Robolectric's default downloader writes a lock file in the user's home.
    systemProperty("robolectric.offline", "true")
    maxHeapSize = "2g"
    dependsOn(prepareRobolectricSdk)
    systemProperty("robolectric.dependency.dir", layout.buildDirectory.dir("robolectric-sdk").get().asFile.absolutePath)
}

// Optional local compile input, never a Gradle property or checked-in default.
// Evaluate only inside the task action; do not serialize this value in configuration/build caches.
val bookHubDefaultSources = layout.buildDirectory.dir("generated/bookHubDefault/java")
val generateBookHubDefault by tasks.registering {
    outputs.dir(bookHubDefaultSources)
    doNotTrackState("Optional local service target is generated afresh and must never enter build caches")
    notCompatibleWithConfigurationCache("Reads optional local input only at execution")
    doLast {
        val raw = System.getenv("LEAFREADER_DEFAULT_BOOKHUB_ORIGIN").orEmpty().trim()
        val origin = if (raw.isEmpty()) "" else {
            val u = runCatching { URI(raw) }.getOrNull()
            require(u != null && raw.length <= 2048 && u.scheme.equals("https", true) &&
                !u.host.isNullOrBlank() && u.rawUserInfo == null && u.rawQuery == null && u.rawFragment == null &&
                u.rawPath.orEmpty() in listOf("", "/") && u.port in -1..65535 && u.port != 0) {
                "Optional BookHub default must be an HTTPS origin without credentials, path, query or fragment"
            }
            URI("https", null, u.host.lowercase(), if (u.port == 443) -1 else u.port, null, null, null).toASCIIString()
        }
        val literal = origin.replace("\\", "\\\\").replace("\"", "\\\"")
        val file = bookHubDefaultSources.get().file("app/leafreader/data/CompiledBookHubDefault.java").asFile
        file.parentFile.mkdirs()
        file.writeText("package app.leafreader.data;\npublic final class CompiledBookHubDefault {\n" +
            "  private CompiledBookHubDefault() {}\n  public static final String ORIGIN = \"" + literal + "\";\n}\n")
    }
}
android.sourceSets.getByName("main").java.srcDir(bookHubDefaultSources)
tasks.named("preBuild") { dependsOn(generateBookHubDefault) }

// Unreleased fixed-engine integration. Off for normal builds; no imported script engine is enabled.
if(providers.gradleProperty("experimentalWebBook").orNull=="true") {
 dependencies.add("implementation",project(":legado-webbook"))
 val sdk26=configurations.create("robolectricLegacySdk")
 dependencies.add(sdk26.name,"org.robolectric:android-all-instrumented:8.0.0_r4-robolectric-r1-i7")
 tasks.named<Sync>("prepareRobolectricSdk"){from(sdk26)}
 dependencies.add("androidTestImplementation","androidx.test:runner:1.5.0")
 dependencies.add("androidTestImplementation","androidx.test.ext:junit:1.1.5")
 dependencies.add("androidTestImplementation",dependencies.platform("androidx.compose:compose-bom:2024.12.01"))
 dependencies.add("androidTestImplementation","androidx.compose.ui:ui-test-junit4")
 android.sourceSets.getByName("androidTest").java.srcDir("src/engineExperimentAndroidTest/java")
 android.sourceSets.getByName("androidTest").assets.srcDir("src/engineExperimentAndroidTest/assets")
 android.sourceSets.getByName("main").java.srcDir("src/engineExperiment/java")
 android.sourceSets.getByName("test").java.srcDir("src/engineExperimentTest/java")
 android.sourceSets.getByName("test").resources.srcDir("src/engineExperimentTest/resources")
}
