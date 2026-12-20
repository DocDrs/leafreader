# Legado 白名单值解释器（未发布工程阶段）

目标仍为固定语料上的实际兼容，不以多接收 JSON 代替可读。951 原始候选与 743 去重文字定义分母不变；损坏、重复、非文字、JS 和原版运行状态仍分别记录。阶段一为 `06aba6813990abde0e932c2bc290a7bfe4aa1727`，本文件说明其后的实现。

## 实际执行模型

没有加入 JavaScript 引擎、WebView 或动态宿主桥。识别到的有限表达式在导入时编译成自写 AST；运行时只有输入值、当前响应 URL、该独立来源身份和只读响应数据。其他写法明确拒绝。原规则无需改成新的 JSON 格式；原来有效的 canonical v1 标识和存储路径不变，已有下载内容不因新能力自动重取或重写。

可以使用 `@js:表达式`、末尾 `<js>表达式</js>`、选择规则后的白名单变换及 `{{标量}}` 模板。例如：

```text
#content@text@js:result.trim()
@js:JSON.parse(result).chapters.map(x => ({title:x.name,url:x.url}))
/book/{{$.id}}
{{baseUrl.replace('/book/','/toc/')}}
/search?q={{encodeURIComponent(key)}}&page={{page-1}}
```

- 字符串：trim、大小写、replace/replaceAll、match、split、slice/substring/substr、indexOf/lastIndexOf、charAt、concat。正则由 RE2/J 执行，有限 g/i/m/s 标志、最多 32 捕获组；不执行替换回调，不支持回溯引用、环视或其他 JS 正则语义。替换支持普通文字、`$$`、`$&`、数字捕获；前后全文插入等仍不支持。
- 数组：map/filter 的有限箭头表达式、join、slice、reverse、concat，及简单属性和索引。所有外部输入先转成私有数据副本；reverse 保留局部别名语义，但不改变外部 DOM、源字段或缓存。没有任意回调函数、函数声明、循环或递归调用。
- JSON：有界严格 JSON.parse 与 JSON.stringify、对象/数组字面量。支持对象数据字段 `book`、`chapter` 等；它们不是可访问的全局宿主对象。不能用宽松 JSON 解析把损坏响应当作合法数据。JSONPath 增加有界的 `$..字段`；JSON 对象内的普通字段名也可读取。
- 标量：有限条件、布尔、比较、加减乘和有界整数运算、局部声明/赋值；新增仅含单表达式或既有局部赋值的 if/else 分支，不能放入循环、任意语句或函数。其余不提供完整 ECMAScript 数值、对象或控制流语义。注释和部分明确的换行分隔可识别。const 不能重新赋值。
- URL/表单：模板中的 key 经变换后仍编码为一个组件，显式 encodeURIComponent 或兼容编码指令不会再次编码；裸 key 与旧 page 加减的钳制行为保留。仍仅有匿名 GET/POST 表单、UTF-8/GBK 和精确同源分页；仅额外识别整段 `@js:` 的反引号字面模板，将 `${安全标量}` 编译为相同的有界模板，不执行整段请求脚本。静态 retry 只接受 0–2，且只重试传输 IO 错误；鉴权、维护退避、协议/证书与策略错误不重发，仍逐次检查取消、联网和下载策略。不支持 WebView、任意跨源、JSON POST 或动态头。

`java.getString('固定选择器')` / `java.getStringList('固定选择器')` 是兼容拼写，直接编译成当前响应上的只读选择指令；参数必须是静态规则，不能再嵌入动态指令。`source.getKey()` 直接编译成该独立来源的身份字符串。`java.encodeURI` 仅映射到有界字符编码。`java.base64Decode` / `java.base64Encode` 只是本机数据指令：标准或 URL-safe Base64、UTF-8/GBK 严格文字解码和既有大小限制，不执行解码后的代码。不存在可供代码取出或反射的 java/source 对象；没有 BookHub 配置、会话、Cookie、凭据、文件或任意网络能力。`java.ajax`、存取变量/设备数据、解密/eval、文件和其他宿主方法仍拒绝。

模板不能把未支持的 `@get/@put` 或未识别脚本当成普通文字；末尾 RE2/J 清理按规则执行，不把 `##` 当作正文。模板里嵌套动态清理等未支持组合仍拒绝。

## 资源与错误边界

单程序 4096 字符、1024 词法步、32 解析层、16 语句；数组最多 2000 项、JSON/AST 工作预算 20000，输出最多 1 MiB。字符串处理按输入体量收费；JSON 深度 40，HTML 20000 元素及深度 128。DOM/XPath 仍沿用有界声明式子集，不能将这些限制说成独立进程的硬 CPU/堆沙箱。当前没有全面脚本运行时。

缺少字段、值类型不符、无效 JSON、超限和生成无效 Unicode 有独立错误分类；不当成空搜索或网络失败。失败不保存半章，也不清旧锚点、书架、会话或完整副本。网络目标、同源与公有地址在发请求前验证，HTTP 鉴权和错误状态在解析正文前判断；账号状态不由规则修改。

## 验证口径

`qa/pure-expression-reference.mjs` 只含自写可信样例和显式函数，不加载或 eval 合集程序；用 Node 标准 JS 生成对照结果，单测验证白名单解释器的对应输出。这不是 Android Legado/Rhino 全运行时实测。

另外从冻结语料取原样规则、使用自写响应执行搜索、详情、目录、正文、下载与冷启动离线续读，结果与静态矩阵分开。App 入口回归使用 Robolectric API 34 与实际本机 HTTP：设置粘贴导入、找书、加架、原生翻页、重建后原锚点续读，BookHub 合成会话不被使用或更改。没有确认授权的社区实网样本，不请求未知站点，不把受控通过率冒充实网成功率。

原版行为参考为当前公开 [AnalyzeRule](https://raw.githubusercontent.com/LegadoTeam/legado/master/app/src/main/java/io/legado/app/model/analyzeRule/AnalyzeRule.kt) 的模式/结果传递、[AnalyzeUrl](https://raw.githubusercontent.com/LegadoTeam/legado/master/app/src/main/java/io/legado/app/model/analyzeRule/AnalyzeUrl.kt) 的请求模板，以及 [JsExtensions](https://raw.githubusercontent.com/LegadoTeam/legado/master/app/src/main/java/io/legado/app/help/JsExtensions.kt) 的编码方法。只是语义对照，没有复制 GPL 实现，也没有把这些宿主接口开放给规则。剩余完整运行时的许可、隔离和依赖评估见 [前阶段评估](LEGADO_COMPAT_ENGINE_ASSESSMENT.md)；不能将标准 JS 引擎能跑自写样例，外推为能够运行剩余社区源。

## 原语料指定位置的定向核对

仅在私有 QA 读取原规则，不联网、不执行原程序，不把合集放入源码。400+ 包指定的反引号 POST 模板及有限 retry、1500 包的 key/page 与简单正文 if 分支可编译；正文与 nextContent 分别对同一原响应求值，以自写响应在 App 入口验证。1500 的循环生成后页数组仍拒绝；2500 指定正文不只有 Base64，还含 eval/while/for，整段仍拒绝；July 指定规则依赖第二次网络或浏览器登录，仍归为不支持。单字段通过不代表整个来源可导入或可读。

针对上游 [PR #1182](https://github.com/LegadoTeam/legado/pull/1182) 的自闭合 HTML 锚点，使用自写 `<a/>` / `<a />` 后续正文与 textNodes 回归。当前 jsoup 1.18.3 能保留该夹具的正文，未因此改写源 HTML 或升级依赖；不是原站响应实测。
