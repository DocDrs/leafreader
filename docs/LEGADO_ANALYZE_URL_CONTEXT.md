# Phase15：固定 AnalyzeUrl 与受限共享上下文

承接产品 `06b0bc33f5a50949ab3f274747b0d8a7fd9e2018`、实验报告 `f3dcaa305c583dd9590c23d93a146d53059d4a70`。这是本地、默认关闭的实验接入；没有打包、推送、tag、发布或操作设备。本轮不扩展缓存设施。

## 真正复用的部分

固定官方 Android Legado **3.26101819 / a7d37f1707a70a459ad708f4fe79341d1e42d716** 的完整原文继续按 SHA 校验保留。原有 WebBook 调度、四阶段和 AnalyzeRule 不被另写的规则特例代替。

本轮新增编译 AnalyzeUrl 的 init、analyzeJs、replaceKeyPageJs、analyzeUrl、URL/表单编码、evalJS 绑定流程、put/get 和 UrlOption；HTTP、WebView、DNS/代理、文件、媒体与原宿主方法不编入。NetworkUtils 的编码判定和 AnalyzeUrlNetworkOptions 的标量解析也取原方法。Android 26 使用 URLEncoder 的 charset-name 等价重载。Hutool 5.8.22 与固定上游一致，仅用于 RFC3986/PercentCodec；MulanPSL-2.0 原许可及二进制 SHA 随模块保留。

第一方 Kernel.java 在原安全 scope/ClassShutter/拒绝宿主包装的基础上，启用固定内核的 dynamic current-this/eval-realm 两项语义，并提供有界 plain-data 序列化辅助；原消息、缓存与执行限额不扩展。

ScriptBindings 的 isolate/chainTo/globalThis 来自原版，修改为 safe standard globals、只接受 plain/native 数据、串行 NativeObject 替代 ConcurrentNativeObject；不使用原版任意 Java 对象包装。SharedJsScope 和 BaseSourceExtensions 原文用于审计，不把其远程库加载、全局宿主对象或 CryptoJS 环境搬入产品。

生成与具体适配点：`tools/prepare_webbook_runtime.py`、`tools/generate_analyze_url_core.py`、`legado-webbook/provenance.json`。GPL 原文、上游声明和修改说明在模块 assets/NOTICE 中；本次没有变更第三方许可。

## 明确的请求边界

`WebBookRuntime.officialRequests` 仅由可信本地适配器开启，不读导入 JSON 开关。旧计划默认 false，仍沿原 request compiler，避免模板编码变化或身份迁移。

服务中官方解析器输出 `ResolvedRequest`；父端 `authorize()` 校验已经编码的请求，不再做第二次模板替换：

- 当前来源精确 HTTPS origin，沿现有公共目标和重定向策略；普通匿名 GET/POST。
- 源级与请求级静态无凭据头（先进入原解析、父端再复核）、UTF-8/GBK、表单或有界 JSON 正文、0–2 次重试；query/form/递归 JSON 禁止凭据参数。
- Cookie/Authorization、跨源、私网、DNS/代理、WebView、媒体、任意超时/重定向配置仍拒绝；测试例外只存在于显式信任的本机 TLS fixture。
- 字段白名单、请求大小和阶段配额仍独立验证；BookHub 会话没有进入脚本或跨源请求。

官方 GET query 保留字面 `+`；规则需要以 encodeURIComponent(key) 表达字面加号。旧模式的自动 key 编码保持不变。POST JSON 不再被旧的“只能表单”编译器二次拒绝。正文后页和章节 URL 的标准选项后缀继续保留为逻辑身份的一部分；普通 URL 的旧 ID 算法不变。

## 共享状态的实际范围

编译目录只允许自写程序、已审核内联库和固定自写 `self:codec` 资源别名。规则内 importScript 只返回该编译资源的文本，拒绝网络 URL/文件，不执行远程库或语料脚本。

库函数可使用当前规则的 this/java 绑定；普通 var 不跨规则。显式共享变量只允许有界 JSON（32 键、4096 UTF-8 字节、递归限制），按 source 定义与 book 的状态快照传递：搜索局部状态由原 BookList 复制到每本书，详情/目录/正文/后页在该书快照中继续；source.get/put 是单独的来源状态。书籍存在与活动 chapter/book/local 以 DTO 明确标识，不能由空书名/空章名误判。

失败阶段不提交新状态。库每次从已审核字节重建，**不保留函数、闭包、词法库堆或加密对象**。固定原版对照也表明库中词法 globalThis 与当前规则的显式 globalThis 并非一回事：未经审查共享整个库作用域可能串状态。测试库通过当前绑定访问明确状态；这不是完整 SharedJsScope 等价实现，相关来源仍不能计为兼容。

## 验证与统计

自写场景走 ReaderApp 的设置导入 → 找书 → 加架 → 原生分页 → 重建 ViewModel/来源 → 断网原位置续读。另覆盖两个来源、两本书、请求模板、GET/JSON POST/GBK 表单、相对 URL、后页在下一章边界停止、普通匿名会话、状态/普通临时变量隔离、远程 import 拒绝和凭据字段拒绝。

独立主机 reference 从同一固定原文抽取请求解析方法、编译原 ScriptBindings（仅 safe globals 与串行对象替换），不调用产品 exporter，也不经产品 DTO 解释器。使用相同自写输入核对 URL/方法/正文/charset、当前绑定、临时变量、显式共享状态和另一个来源。它复用少量无网络工具适配，**不是原版整个 Android App 或 Android Binder 实测**。旧独立四阶段正文黄金对照仍保留。另以相同搜索/详情/目录/正文响应输入，独立编译的原版四解析阶段输出自写的首本书名、目录和整章拼页黄金；产品实际来源精确相等。此对照按手动阶段调度，只读回放后页，查询相对 URL/选项后缀的纯工具适配有共用，不是上游 Android HTTP 调度或所有全局堆语义的独立证明。第二本、第二源及重启隔离由产品测试另外覆盖。

固定四包：951 原始项、743 去重文字定义，168 非文字、18 异常单列。默认静态审核仍 120/951（12.62%）、115/743（15.48%）、112 计划；本轮新增完整定义 **0**。727/743 的搜索 URL 含动态模板（既有 IR 能处理其中一部分，新运行时没有逐条授权），203 的请求选项名在子集内、25 含库、71 涉及阶段状态；这些标签相互重叠，**不等于整源通过**。

互斥缺口沿既有逐源矩阵：182 生命周期/普通请求契约、115 未解析库/程序、279 未审核宿主/外部权限、52 计算/选择器 IR 缺口，115 为既有纯 IR 核心候选。新请求与 JSON 状态解决的是可运行实验子集，不能凭此解除整条定义其余阻塞。陌生脚本执行 0、社区 HTTP 0，实网读率未知，未达到 90%。

当前 result DTO 也仍只接受 String/Number/Boolean/null；选择器元素或数组/Map 到脚本的通用安全转换尚未闭合，不能将全原版规则组合算作已运行。

当前最小实质阻碍是审计后通用脚本/库运行范围及完整函数/闭包语义、受限宿主请求契约、真实 Android 隔离和资源回收验收，以及有授权来源的同输入实际响应差分。增加选择器或统计模板不会自动补齐它们。固定内核二进制对应源码独立复建、NIO desugar 精确源码映射仍未闭合。默认保持关闭。

最后补齐源级静态头进入解析的路径：JSON Content-Type 不再等父端合并才被看见；空头按空配置处理，Cookie 等凭据头拒绝。父端同时拒绝用 form 类型伪装 JSON/XML 正文。修正后相关 39 项 Debug/Release、lint、dex 和设备入口编译再次通过；此前带本地 QA 扩展的完整两变体各 571 项通过，补整链黄金断言后的无外部 init Debug 557 项也通过。最后修正后的完整 572 项全量没有再次重跑，不能把此前 571 的时间点省略。

配套验证工程 `phase15_run_checks.py` 可不依赖私有语料重跑最终 39 项；`phase15_reference.py` 生成仅含自写数据的解析/绑定及四阶段黄金。

具体本轮命令、计数和未执行项见 `WEBBOOK_REQUEST_CONTEXT_VALIDATION.json`；Phase14 文档和其 JSON 是上一轮记录。

后续 Phase16 已在实验分支实现有界活库闭包与对象/列表桥接；本文件上文描述 Phase15 当时的每次重建边界。最新能力和设备缺口见 [Phase16](LEGADO_STRUCTURED_VALUES.md)。
