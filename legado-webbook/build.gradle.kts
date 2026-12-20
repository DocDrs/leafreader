import java.security.MessageDigest
plugins { id("com.android.library"); id("org.jetbrains.kotlin.android") }
val generated=layout.buildDirectory.dir("generated/fixed-core")
val prepare by tasks.registering(Exec::class){inputs.dir("vendor");inputs.file("provenance.json");inputs.file(rootProject.file("tools/prepare_webbook_runtime.py"));inputs.file(rootProject.file("tools/generate_analyze_url_core.py"));outputs.dir(generated);commandLine(System.getenv("LEAFREADER_BUILD_PYTHON") ?: "python3",rootProject.file("tools/prepare_webbook_runtime.py"),projectDir,generated.get().asFile)}
val kernel=System.getenv("LEAFREADER_LEGADO_KERNEL_JAR")?.let(::file)?:rootProject.file(".gradle/fixed-kernel/htmlunit-core-js-5.3.0-legado.4.jar")
require(kernel.isFile){"Experimental kernel must be supplied from the fixed licensed upstream snapshot"}
require(MessageDigest.getInstance("SHA-256").digest(kernel.readBytes()).joinToString(""){"%02x".format(it)}=="d720f34285515025e4ccc80a5b92aed42cb26c03a7715ca53583d2c74ae51df7"){"Experimental kernel checksum mismatch"}
android{namespace="app.leafreader.webbook";compileSdk=35;buildToolsVersion="35.0.0";defaultConfig{minSdk=26};compileOptions{sourceCompatibility=JavaVersion.VERSION_17;targetCompatibility=JavaVersion.VERSION_17};kotlinOptions{jvmTarget="17";freeCompilerArgs+=listOf("-XXLanguage:+WhenGuards")};sourceSets.getByName("main").java.srcDir(generated)}
dependencies{
 compileOnly("androidx.annotation:annotation:1.8.1")
 implementation(project(":legado-core"))
 compileOnly(files(rootProject.file("legado-core/build/scoped-html/scoped-jsoup-1.23.2.jar"),rootProject.file("legado-core/build/scoped-html/scoped-JsoupXpath-2.5.3.jar")))
 implementation("cn.hutool:hutool-core:5.8.22")
 implementation(files(kernel));implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0");implementation("com.google.code.gson:gson:2.10.1");implementation("org.apache.commons:commons-text:1.13.1");implementation("org.apache.commons:commons-lang3:3.12.0");implementation("com.jayway.jsonpath:json-path:3.0.0");implementation("net.minidev:json-smart:2.6.0");implementation("com.google.re2j:re2j:1.9")
}
tasks.named("preBuild"){dependsOn(prepare,":legado-core:preparePinnedHtml")}
