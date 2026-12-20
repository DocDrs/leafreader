# 固定核心、命名空间适配与许可证

本模块直接复用 Legado 3.26101819，提交 `a7d37f1707a70a459ad708f4fe79341d1e42d716` 的五个无脚本解析文件，原文保留在vendor，逐文件SHA见provenance.json。原文件中的作者信息不变，GPL-3.0正文同附；项目根GPL不替换其他依赖许可。

2026-12-02新增适配：PinnedSelectors、日志抑制、Gradle编排、tools/prepare_legado_html.py。这些代码按项目GPL-3.0提供，不冒充上游原作。构建只机械改写生成副本中的jsoup导入和两个已核验jar的类常量池引用/入口命名空间；原vendor不改。jar签名、模块描述及非Android多版本变体不保留，原LICENSE/NOTICE保留。变更摘要及原/新jar哈希生成到build/scoped-html/scoped-manifest.json，生成物不进Git。

应用继续使用org.jsoup 1.18.3处理EPUB/OPDS等既有流程。书源内核的jsoup 1.23.2及JsoupXpath 2.5.3私有化到app.leafreader.legadoshadow.jsoup；两个DOM不互传。source HTML只通过上游SourceHtmlParser，XML声明使用XML解析器；不修改应用全局TagSet。

仅HTML/CSS、XPath、受限JSON路径执行进入该模块；导入侧先检查规则、正则和资源上限。属性正则使用RE2，不能回落到上游Java回溯正则。源字段不授予I/O能力。本模块无AnalyzeRule、Rhino、WebView、JS宿主、账户、Cookie、文件或网络桥。它不是完整Legado运行时；其余原版整链只在独立本地参考工程中运行。

运行依赖：jsoup MIT、JsoupXpath Apache-2.0、JsonPath/json-smart/accessors-smart Apache-2.0、commons-lang3 Apache-2.0、ANTLR/ASM BSD-3-Clause、SLF4J MIT、RE2/J BSD-3-Clause。原许可和能取得的版权/NOTICE保存在src/main/assets/licenses/legado-core与licenses。未捏造上游未提供的NOTICE。Google desugar_jdk_libs_nio 2.1.5运行支持另按GPL-2.0+Classpath Exception保留许可，不以本项目GPL-3.0重新许可。

未来公开二进制必须同时对应准确源码提交/tag，包含vendor、适配源、命名空间脚本、锁定依赖与构建步骤，以及各原许可和修改告知。不得发布含私有默认源的APK。当前没有发布或tag，也未宣称90%兼容。

2026-12-02（Phase 20）修改：PinnedSelectors 的既有 RE2 属性过滤增加返回同一作用域元素列表的入口，未改 vendor 原文或启用 Java 回溯正则。应用校验层允许固定 JsoupXpath 的末尾 html() DOM 序列化，W3C 旧求值器不增加扩展函数。原生搜索按固定 BookList 的空书名跳过行为适配，缺失链接仍保持更严格的明确错误。均为项目 GPL-3.0 适配修改，不增加脚本或宿主能力。
