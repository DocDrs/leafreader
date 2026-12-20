# 固定 Legado WebBook 整链：Phase13 本地实验集成记录

后续 Android 整阶段服务及缓存提交日志见 `LEGADO_ANDROID_RUNTIME_INTEGRATION.md`；下文保留 Phase13 当时的验证和未完成边界。

本轮从 `f006e20076b2ed71954107a4dfbee08dbbe0fe81` 新建 `integration/gpl-webbook-runtime-local`，不替换旧安全路径，不构建或发布 APK。

已完成第一条受控产品链路：固定官方 `WebBook.searchBookAwait → getBookInfoAwait → getChapterListAwait → getContentAwait` 调度调用官方四阶段解析。通过真实 ReaderApp 默认导入注册表、找书、加架、原生正文分页、重建 ViewModel/来源后离线恢复原章和偏移。脚本、数据、HTTP 都来自自写夹具。正文与独立编译的固定官方四阶段同输入结果逐字相等。

**这不是通用完整运行时已经交付。** 实验入口须显式构建开关和可信代码注册整份定义授权；没有通用 Android 脚本驱动，也没有默认启用社区脚本。当前可运行脚本后端是主机测试中的受限 JVM 子进程。普通安装版继续使用原安全子集。

## 真正复用与边界

- `legado-webbook/vendor` 保存固定 Legado 3.26101819 / `a7d37f1707a70a459ad708f4fe79341d1e42d716` 的 17 个原始文件，逐文件 SHA 在 `provenance.json`。16 个编译：WebBook 调度、BookList、BookInfo、BookChapterList、BookContent、AnalyzeRule、五个选择器/规则拆分文件、AnalyzeByRegex、RuleData/Interface、AppPattern、HtmlFormatter。原始 AnalyzeUrl 保留审计，不编译。
- 生成副本改变包命名空间以避免与旧内核冲突。AnalyzeRule 另加一个 `boundedRuleData` 内部绑定供 DTO 序列化器读取本阶段变量；该对象不进入脚本端。原始 vendor 字节不变，修改告知同附。
- Android UI、Room、更新/批量缓存及完整原 App 宿主不纳入。第一方 Book/Chapter DTO 保存固定阶段需要的字段和变量；只调用 await 入口。父端拥有请求和缓存。
- 网络由 `RequestPort` 交给栖页既有安全请求编译器及按来源隔离的匿名 HTTPS 客户端。重用 GET/表单 POST、UTF-8/GBK、静态无凭据请求头和有界标量模板；非搜索资源显式取消 key 必需条件，默认旧接口仍要求 key。TLS、同源、公开目标/测试例外和 Cookie 限额不放松。
- 未移植完整 AnalyzeUrl 的动态 JS 请求、全部章节请求选项、WebView/登录检测、代理、挑战处理等。通用 ajax/宿主函数、远程规则库、批量缓存也未开放，不会把它们默认为已支持。
- 普通匿名 Cookie 由源专属 HTTP 客户端保存，不进入脚本帧。没有 BookHub/WebView/账户、密码、设备或文件对象桥。
- `ScriptPort` 只收 JSON、字符串及四类有界状态（source/book/chapter/local）；逐次 sourceId/requestId、代码/库 SHA 对应验证后，先检查 JSON 大小/深度，再提交状态。通用 Java 反射和原版 `java=this` 不传入脚本。
- 规则库已验证一个自写纯函数库，库正文和阶段正文均须独立哈希授权。跨调用 JS 全局堆/共享加密作用域尚未实现；当前子进程按调用重建，仅显式 DTO 状态延续。
- 宿主 URL 适配对 `?p=2` 保留当前页路径，维持栖页旧行为。固定上游辅助函数使用 Java URL，在此情形落到目录路径；本地 HTTPS 夹具曾实际得到错误后页，已将这一差异明确放在第一方适配层，未改 vendor。

## 产品入口与数据

`LegadoRuntimeRegistry` 是稳定的可选入口，ReaderViewModel 和 LegadoSources 默认通过它；未注册插件时原样回落 LegadoRules/LegadoSource。注册只能由编译的可信应用代码调用，导入 JSON 无法安装引擎、声明自己的脚本授权或启用运行通道。注册租约支持嵌套和乱序关闭，不会恢复已关闭运行时。

实验 `ApprovedWebBookPlugin` 按整份规范 JSON 匹配可信授权，仍要求用户确认内容可下载和离线保留；未授权定义交还旧审核，不把失败伪装成成功。来源 ID 仍由原 LegadoDefinition JSON 派生；旧来源不被实验插件接管，旧书架、缓存、进度、队列和会话不重写。

新受控来源在单独 `legado-webbook-experiment-v1/<sourceId>` 保存带 SHA 的原生文本缓存，沿用书 URL 摘要和目录版本/章 URL 摘要身份方法。已测单协调器下的完整缓存、错误代码/回复拒绝而不发布新结果、来源/VM 重建及 offset 137 原位恢复；未证明 OS 杀进程、跨实例/后台队列、内容版本更新和清除迟到响应的完整事务语义。正文阶段对 book/chapter 变量的后续落盘也未闭合。当前磁盘缓存多实例代际保护仍需统一到现有下载存储层，禁止将此实验实现当作日常下载替代。

## 运行和复现

普通构建无开关，不包含本模块及脚本内核。

实验构建需要 `-PexperimentalWebBook=true`；脚本内核从受许可的固定快照提供，设置 `LEAFREADER_LEGADO_KERNEL_JAR`，或放入本机忽略目录 `.gradle/fixed-kernel/htmlunit-core-js-5.3.0-legado.4.jar`。构建先核 SHA-256：

`d720f34285515025e4ccc80a5b92aed42cb26c03a7715ca53583d2c74ae51df7`

固定上游对应路径：`third_party/maven/org/htmlunit/htmlunit-core-js/5.3.0-legado.4/htmlunit-core-js-5.3.0-legado.4.jar`。本仓不提交二进制。保留其 Apache/MPL 原文、NOTICE、Rhino 差异和上游声明的源版本；尚未独立复现该二进制，不以声明代替构建证明。

当前主机回归使用配套本地实验工作树：先 `python3 build.py`、`python3 gpl-core/build_core.py`，运行 `lab.gpl.FullReferenceOracle` 写出自写黄金结果；测试 init 仅提供外部子进程的 Java/classpath/reference 路径，不将参考版 jsoup 放入 App 类路径。随后运行：

```text
./gradlew --offline --no-daemon --max-workers=1 \
  -Pkotlin.compiler.execution.strategy=in-process -PexperimentalWebBook=true \
  -I <controlled-runtime-test.init.gradle> \
  testDebugUnitTest testReleaseUnitTest lintDebug lintRelease \
  :app:mergeExtDexDebug :app:mergeReleaseAssets
```

配套工作树、私有语料 init 和当前绝对路径不是可公开发行的独立测试分发方案；正式候选还需收敛为自包含构建/受控测试和对应源码包。

## 验证口径与下一步

四包仍固定 951 原始条目/743 文字定义。实验来源不属于四包，不加入分子；旧静态审核仍为 120 原条目、115 文字定义、112 计划。实际站点可读率未知，社区脚本执行/社区网络访问为 0。

本轮可核实范围是主机 Robolectric API34 和可编译的 Android 模块：自写动态值/规则库/显式分阶段变量/正文后页；独立官方四阶段对照；本机受信 HTTPS 正常匿名会话及两来源 Cookie 隔离；未知代码、错误回复身份、深层结果拒绝和旧进度保留。Debug / Release 各 538 项、0 失败 / 错误 / 跳过，另有 21 项主机测试通过。lint 无错误：App 每变体各有原有 InlinedApi、GradleDependency 警告，新模块每变体有一个 GradleDependency 警告。实验外部 dex、Release assets 及默认 Release Kotlin 编译成功；普通依赖图无实验模块或脚本内核。逐项计数、日志摘要和 SHA 见 `WEBBOOK_RUNTIME_VALIDATION.json`。

发布前首先要接上 Android 系统隔离的整个执行端（当前脚本端和 Java 正则/选择器均未获设备隔离证明），落实 CPU/内存、分片与取消；再补齐完整安全请求、共享 JS 生命周期和下载存储协议。只验证自己编写或明确审核准许的程序。没有设备/源权限时保持关闭，不用受控通过数声称 90%。

已保存先前维基文库 `道德經 (王弼本)` 固定 revision 12824403 的许可和响应准备，因本轮优先级改为整引擎而暂停；未做该真实页面的引擎差分，不计四包。没有请求未经核准的合集站点。
