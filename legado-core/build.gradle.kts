plugins { id("com.android.library"); id("org.jetbrains.kotlin.android") }
val pinnedHtml by configurations.creating { isTransitive=false }
val scoped=layout.buildDirectory.dir("scoped-html")
val generated=layout.buildDirectory.dir("generated/pinned")
val preparePinnedHtml by tasks.registering(Exec::class) {
 inputs.files(pinnedHtml);inputs.file(rootProject.file("tools/prepare_legado_html.py"));inputs.dir("vendor");inputs.file("provenance.json")
 outputs.dir(scoped);outputs.dir(generated)
 doFirst {
  commandLine(System.getenv("LEAFREADER_BUILD_PYTHON") ?: "python3",rootProject.file("tools/prepare_legado_html.py").absolutePath,
   "--jsoup",pinnedHtml.files.single{it.name=="jsoup-1.23.2.jar"}.absolutePath,
   "--xpath",pinnedHtml.files.single{it.name=="JsoupXpath-2.5.3.jar"}.absolutePath,
   "--module",projectDir.absolutePath,"--out",scoped.get().asFile.absolutePath,"--sources",generated.get().asFile.absolutePath)
 }
}
android { namespace="app.leafreader.legadocore"; compileSdk=35;buildToolsVersion="35.0.0"
 defaultConfig {minSdk=26}
 compileOptions {sourceCompatibility=JavaVersion.VERSION_17;targetCompatibility=JavaVersion.VERSION_17}
 kotlinOptions {jvmTarget="17"}
 sourceSets.getByName("main").java.srcDir(generated)
}
dependencies {
 pinnedHtml("org.jsoup:jsoup:1.23.2");pinnedHtml("cn.wanghaomiao:JsoupXpath:2.5.3")
 compileOnly("androidx.annotation:annotation:1.8.1")
 implementation(files(scoped.map{it.file("scoped-jsoup-1.23.2.jar")},scoped.map{it.file("scoped-JsoupXpath-2.5.3.jar")}).builtBy(preparePinnedHtml))
 implementation("org.apache.commons:commons-lang3:3.12.0")
 implementation("org.antlr:antlr4-runtime:4.7.2")
 implementation("com.jayway.jsonpath:json-path:3.0.0")
 implementation("net.minidev:json-smart:2.6.0")
 implementation("org.slf4j:slf4j-api:2.0.17")
 implementation("com.google.re2j:re2j:1.9")
}
tasks.named("preBuild"){dependsOn(preparePinnedHtml)}
