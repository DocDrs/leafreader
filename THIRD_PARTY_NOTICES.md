# 第三方依赖

本项目未复制 BookHub 或起点代码与素材。APK 包含标准 Android 开源依赖，所有权与许可归各原作者：

| 项目 | 许可证 | 官方来源 |
| --- | --- | --- |
| AndroidX / Jetpack Compose / Material3 / Lifecycle / Activity / Core | Apache-2.0 | https://android.googlesource.com/platform/frameworks/support/ |
| Kotlin 标准库与构建插件 | Apache-2.0 | https://github.com/JetBrains/kotlin |
| kotlinx.coroutines | Apache-2.0 | https://github.com/Kotlin/kotlinx.coroutines |
| JSpecify 1.0.1（RE2/J 注解依赖） | Apache-2.0 | https://jspecify.dev/ |
| RE2/J 1.9（有界正则清理） | BSD-3-Clause | https://github.com/google/re2j |
| jsoup 1.18.3（解析已取得的 EPUB、HTML 字符串） | MIT | https://jsoup.org/ |
| OkHttp 4.12.0 / Okio（Legado 匿名请求） | Apache-2.0 | https://github.com/square/okhttp |
| OkHttp MockWebServer 4.12.0（仅本地测试，不进 APK） | Apache-2.0 | https://github.com/square/okhttp |
| Robolectric（仅测试，不进 APK） | MIT | https://github.com/robolectric/robolectric |
| JUnit 4（仅测试） | EPL-1.0 | https://junit.org/junit4/ |
| Gradle Wrapper（构建工具） | Apache-2.0 | https://github.com/gradle/gradle |

运行时字体由 Android 系统提供，不另打包字体。构建工具、SDK、JDK 与缓存不包含在源码 ZIP 中。

Apache-2.0 全文随本项目放在 `licenses/Apache-2.0.txt`，并在 APK assets 中提供。
jsoup 的原始 MIT 声明随 JAR 提取至 `licenses/Jsoup-MIT.txt`，同时在 APK assets 中提供。上游 BookHub 附件未提供项目级许可，未将其代码、原始附件、资源或凭据打包。0.4 仅依据用户授权将原客户端生产默认 HTTPS origin 作为独立配置预填，可由用户覆盖。

## OpenCC 离线繁转简字典

使用 BYVoid/OpenCC ver.1.1.9（commit `556ed22496d650bd0b13b6c163be9814637970ae`）的原始 `TSPhrases.txt`、`TSCharacters.txt`、`STPhrases.txt`、`STCharacters.txt` 与 t2s 配置，许可证 Apache-2.0；作者 BYVoid 与 OpenCC 贡献者（原 AUTHORS 同附）。原字典未修改；纯 Kotlin 转换及原始坐标映射由本客户端实现。官方来源 https://github.com/BYVoid/OpenCC ，许可证全文见 `licenses/OpenCC-Apache-2.0.txt`，APK assets 同附。转换不涉及网络，不作正文文件的永久改写。

RE2/J 的原始许可保存在 `licenses/RE2J-BSD.txt`，APK assets 同附。只通过 RE2/J 执行导入的正则，不支持回溯引用或环视；限制规则长度、替换输出与响应体大小。

## 项目许可证与对应源码

栖页项目代码采用 GPL-3.0，正文见根 `LICENSE`，并随应用分发。下列第三方组件保留各自的许可、来源和原署名。发布应用时应指向该版本的准确源码及构建所需的修改和脚本。

## 已接入的GPL声明式解析模块

`legado-core`采用固定Legado3.26101819的五个GPL-3.0解析文件，原文、哈希和GPL正文保留。适配及命名空间修改见 `legado-core/NOTICE.md`，完整源码含生成脚本与原始vendor。源码出处 https://github.com/LegadoTeam/legado/tree/a7d37f1707a70a459ad708f4fe79341d1e42d716 。

主应用jsoup1.18.3保持；书源内核隔离使用jsoup1.23.2（MIT）/JsoupXpath2.5.3（Apache-2.0）。其余新增JSONPath3.0.0、json-smart/accessors-smart2.6.0、commons-lang3（Apache-2.0）、ANTLR4.7.2/ASM9.7.1（BSD-3-Clause）、SLF4J2.0.17（MIT），许可随模块assets保存。Google desugar_jdk_libs_nio2.1.5按GPL-2.0 with Classpath Exception，原文本及版本来源说明随应用assets保留。不同许可的原作者和声明不因项目采用GPL而改变。

该模块不包含Rhino或原版JS/账户/文件/网络宿主。完整15文件参考仍属于独立本地验证工程。未来APK必须对应本项目准确源码、构建和适配脚本链接，并核对依赖对应源码；本轮没有公开发行。

## 可选 WebBook 整链实验模块（默认不编入）

`-PexperimentalWebBook=true` 另外接入 `legado-webbook`：固定相同上游提交的 WebBook 调度与四阶段解析，原版及生成编译输入以模块的来源清单与生成脚本为准。GPL 原文、逐文件来源/哈希、命名空间及 DTO 修改声明见 `legado-webbook/NOTICE.md`、`provenance.json` 和同模块 assets。父端有界传输替换 Android 原 App 宿主，不开放原宿主桥。

该实验另用 commons-text 1.13.1（Apache-2.0，commons-lang3 实际解析至 3.17.0），其 LICENSE/NOTICE 随模块保存。实验要求本机提供固定 htmlunit-core-js 5.3.0-legado.4 二进制，不提交 JAR；保留上游 Apache/MPL 许可、NOTICE、Rhino 差异及声明的源版本。声明尚未被独立二进制重建证明。普通构建不加入此依赖，不授权实验分发。接入及未完成项见 `docs/LEGADO_WEBBOOK_ENGINE_INTEGRATION.md`。
