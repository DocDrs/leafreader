> 本文记录已交付的 1.2.0 基线。未发布工程分支的扩展与安全边界见 [白名单值解释器](LEGADO_PURE_EXPRESSIONS.md)，不能把基线的限制表当作新增能力已全面兼容。

# Legado 1.2.0 兼容范围

入口：设置 → Legado 书源 → 导入。支持 Android 版导出的现代嵌套 JSON；可选文件或粘贴。导入仅解析声明，不访问合集中的站点。通过项保存，未通过项显示序号、源名和各字段原因，重复规则去重。全损坏/超限不会覆盖旧来源；局部损坏只恢复独立且完整的对象。20 MB、5000 条审核上限；单条恢复扫描 512 KB、JSON 深度 40。大型文件用摘要展示，结果每页 25 条，避免一次创建数千长错误视图。

语法核对依据：[Legado Android 原版 AnalyzeByJSoup](https://github.com/LegadoTeam/legado/blob/master/app/src/main/java/io/legado/app/model/analyzeRule/AnalyzeByJSoup.kt)。执行器为自写子集，未复制上游规则代码。正则引擎使用 [RE2/J](https://github.com/google/re2j)。

## 运行子集

- 必需：bookSourceName、bookSourceUrl、searchUrl；ruleSearch 的 bookList/name/bookUrl；ruleToc 的 chapterList/chapterName/chapterUrl；ruleContent.content。ruleBookInfo 可空；init 若提供则选取第一个匹配详情上下文。
- searchUrl 只允许同源 GET，变量为 {{key}} 与 {{page}}。UTF-8 关键词编码保留字面 +。仅明确 HTTPS 源（本机回环 HTTP 仅用于测试），无跨源、凭据 URL、请求脚本或 POST 配置。
- CSS，可带 @css:（大小写均可）；多级 @；旧式 class.xxx、tag.xxx、id.xxx、text.xxx（自身文字包含）、children。末段 @text、@textNodes、@ownText、@html、@all 或 href/src/content/title/data-src/data-href/value/alt。列表只选择元素，不以文字/属性结尾。
- 索引 .0、.-1、!0:2（列举并排除）、[0,2]、[1:3]、[-1:0]、[0:6:2]（两端包含）。不是完整 Legado 索引语法；省略区间端点、不合法步长明确拒绝。|| 取第一个非空结果，&& 按声明顺序合并；无 %% 交错合并。
- 简单 JSON 路径 $.a.b、$.a[0]、$.a[*]。无 XPath、JSONPath 过滤、动态变量、正则 DOM 选择器、:has 或 Tauri 脚本。
- 字段内 选择器##正则##替换；ruleContent.replaceRegex 为 正则##替换（替换可空）。仅 RE2/J 支持的正则，允许数字捕获组替换；不支持回溯引用、环视、脚本、动态表达式或 Legado 的提取模式。正则最长 1024、规则 4096、替换 512；处理时限制输出，不调用 JVM 回溯正则解释用户模式。
- ruleSearch.nextUrl；ruleToc.nextTocUrl 最多 20 页 / 1000 章；ruleContent.nextContentUrl 最多 12 页 / 每章 512 KB。按声明顺序拼接，下一页须唯一、同源、非循环，不能指向另一个目录章。目录全部取得后才落盘，章节全部取得及清理成功后才落盘；任何失败不会将半页标成完整缓存。没有下一页链接视为结束，无法替站点判断隐藏的未声明页面。

## 不运行及不保存的内容

发现/分类/评分等展示元数据、exploreUrl/ruleExplore、未使用的 jsLib、Cookie 开关只丢弃，不运行、不创建 Cookie。静态 header 仅在无凭据且为 User-Agent/Accept/Accept-Language/Content-Type 时允许导入，但不持久化或采用；其余头、动态头、账号/密码/Token、非空登录/支付规则或未支持运行字段均拒绝并指出字段。元数据中的脚本不进入执行计划。书籍内容中的脚本同样不运行。所有请求匿名、精确同源，BookHub 会话不会交给 Legado。

## 验证及兼容边界

使用自写规则、正文、图片、本机 HTTP MockWebServer 和受控 WireTransport，覆盖搜索/详情/目录/多页正文、加架、原生翻页、重建后断网续读、部分/完整缓存、清除竞态、401/网络失败与分页循环/跨源/跨章。旧版 v1 canonical 规则重新解析保持字节及 ID；旧版生成的目录/正文缓存在新版离线适配器读取及原锚点续读另作外部回归。规则内容变化仍形成新的 source ID，不按名称合并来源或进度。

四份用户原始合集只在私有外部 QA 目录离线审核，不内置来源、规则、站点地址或正文；这不是对这些站点的联网可读或授权背书。安装包无合集、测试书及 BookHub 私有默认地址。设备已保存的数据不清除。Robolectric/Compose 的主机 UI 验证与真实设备不同；无设备时不声称 pm install -r、系统杀进程、GPU 或手机网络实测。
