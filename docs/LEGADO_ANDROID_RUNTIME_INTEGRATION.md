# Phase14：Android 整阶段实验执行端与缓存事务

后续请求/共享上下文接入见 [Phase15](LEGADO_ANALYZE_URL_CONTEXT.md)；本文保留 Phase14 当时的范围与实测记录。

从产品 `ea034fff46cfd53d7b0ddbe33fe580fcb97b882f`、实验报告 `9ef0cfdadd430d613cbbc1c70cfc0daf3d2144a2` 承接。仍为本地、默认关闭的集成；本轮不生成安装包、不操作设备、不发布。实际检查计数及日志摘要见 `WEBBOOK_ANDROID_RUNTIME_VALIDATION.json`。

## 稳定入口与复用范围

`WebBookRuntime` 是原生数据层的稳定接口。`WebBookEngine` 调用固定官方 3.26101819 / `a7d37f1707a70a459ad708f4fe79341d1e42d716` 的 WebBook await 调度及四阶段；`AndroidWebBookRuntime` 把整个阶段交给 `FullWebBookWorker`。官方调度、AnalyzeRule、选择器与正则在实验服务中执行，父进程保留普通模型、受控匿名请求及缓存发布。

`legado-webbook` 仍只在 `-PexperimentalWebBook=true` 时编入。ReaderApp 默认导入注册表只接受可信编译代码安装的整份定义授权；导入 JSON 不能打开运行通道。脚本端只执行编译目录中的自写程序和已列出的纯函数库，未知社区脚本既不运行也不因为存在 Rhino 就算兼容。普通构建、旧 81 个计划、来源/书/章 ID 和旧缓存路径保持原路径。

Binder 连接、UID 校验、API26 普通绑定、API29+ 命名绑定、死亡/超时回收及资源分块来自既有第一方实验代码，不重新设计一套 IPC。源文件输入哈希、适配点见 `legado-webbook/isolation-provenance.json`。新增整阶段只传 JSON；服务未导出，声明 isolatedProcess。没有文件描述符、Context、账户、凭据、WebView 或任意宿主对象桥。

## 请求与生命周期

- 服务通过 `engine.read` 请求父端执行当前来源的匿名请求；父端仍用原安全来源/网络编译器和独立 CookieJar。没有网络客户端或 BookHub 会话对象传进服务。
- 已接通静态 GET、表单 POST、UTF-8/GBK、无凭据静态请求头、有限重试、相对 URL、查询参数后页及章节 URL 的标准选项后缀。选项不会被当作物理 URL；有选项的新逻辑章身份保留选项，既有普通 URL 身份不变。
- Cookie 仍只在源专属父端内存里，沿原域/path/secure/expiry/容量规则；显式 true/false/缺省不被更改。所有目标仍需同源 HTTPS 和既有公开目标检查，测试例外仅给本机受控 TLS 服务。
- source/book/chapter/local 变量通过有界快照返回；详情/目录、正文及后页的变量继续传递，正文阶段的 book/chapter 变化也写入缓存事务。异常回复不发布新状态。
- 网络/授权错误在父端保留原错误分类，不信任子端自行声明授权状态。回调内部超时映射成网络超时，避免当作用户取消而一直显示加载中。401 不提供恢复正文路径。
- **仍未实现完整上游 AnalyzeUrl 和共享 JS 堆语义**：动态请求 JS、全部 body/章节选项、共享加密/global scope、远程库、浏览器登录/挑战和原宿主桥不开放。当前规则库每次在受限作用域重建，显式变量持久化不等于保留函数/闭包对象。

## 消息与执行限额

普通消息不超过 48 KiB，二进制块 8 KiB；逻辑 JSON 信封最多 2 MiB。原始响应/正文仍最多 512 KiB，没有以扩大正文上限掩盖协议缺口。阶段输入、结果和嵌套 HTTP 回调均使用有 SHA、顺序、请求/来源身份及逐块确认的传输；同一方向只允许一个块等待确认。源状态每类 32 项/32 KiB、单值 4096 字符，禁止原型键。

每阶段最多 48 次读、合计 2 MiB 响应、读调度 30 秒。整阶段服务 watchdog 45 秒；原脚本/探针 watchdog 仍为 2.5 秒。自写脚本解释器保留 200,000 步、约 1 秒的指令观察预算和栈深限制；原生辅助调用仍依赖外部 watchdog。长客户端在 120 次调用后轮换，避免撞上旧协议 128 次序号边界，显式状态留在父端。

这些是代码限额及主机受控验证，**不是 Android 内存/UID/调度效果已经实测的保证**。进程 heap、系统杀死与回收、Binder 并发缓冲区、低端性能和 API26 真系统行为仍须专用设备验证。没有把主机回放当成真实 Binder。

## 缓存与现有下载/清理衔接

原生来源仍保留独立实验目录 `legado-webbook-experiment-v1/<sourceId>`，不移动或重写旧正式缓存。新增按书持久 epoch、清理待办，并复用 `IndependentSourceIo` 的跨实例锁和原下载策略。后台队列重建经默认注册表寻找同一运行时，不再硬回到旧来源工厂；替换/关闭来源会释放执行端。

书籍、目录、正文和源变量先写入带 SHA 的临时集合，文件 sync 后原子提交日志，再应用重命名；读者在共享锁内先恢复提交。恢复先检查整组哈希和目标范围，才继续应用尚未完成的重命名。取消发生在提交前不会改旧组；提交后不在组内接受取消，重启可完成剩余应用。这里验证的是可重现的提交中断/恢复模型，不是实机断电保证。

清除先持久化该书 epoch 和清理待办，再等待旧 IO。旧响应、旧队列 nonce 或旧代际不能发布；新来源实例和重开会先完成待办。整本完成只在目录及所有实际正文通过检查后写标记，兼容旧 v1 标记。全局占用统计包含实验副本和临时事务文件。

**用户操作仍走现有 App 清理事务**：清除下载同时清阅读进度、保留书架；移出同时清副本/进度。提供器的 `clear()` 只处理内容文件，单独调用提供器的测试保留 ReadingStore 是为了区分两层职责，不能据此称用户清除保留进度。来源/账号隔离、同 ID 其他书及旧布局设置不被清理。

## 已走的真实入口和验证口径

实际 ReaderApp 设置导入 → 找书 → 加架 → 原生正文分页 → 返回 → 重建 ViewModel/来源后离线原位续读，使用同一注册表和整阶段执行路径。网络失败后的“返回刚才那页”、401、实际长按清除/移出确认、清除后的首次阅读也从 App 验证。受控 TLS 服务验证正常匿名 Cookie 和两个来源不串会话。固定官方独立 oracle 的同输入书名、目录、正文对照通过。

设备入口位于 `app/src/engineExperimentAndroidTest`：真实 UID/非敏感私有探针、Socket 权限、FD 拒绝、超时/崩溃/绑定死亡、两个来源 512 KiB 输入，以及真实 App 导入到离线续读。它们本轮只编译，未执行。

四包固定 951 原始项、743 去重文字定义；168 非文字、18 异常仍单列。实验自写来源不加进分子，默认静态审核仍 120 原项/115 文字定义/112 计划。没有社区请求、没有执行陌生脚本；实网可读率未知，不能称已达到 90%。

## 可复现与尚未验收

普通构建不需要实验脚本内核。实验构建仍需从固定上游快照提供 SHA-256 为 `d720f34285515025e4ccc80a5b92aed42cb26c03a7715ca53583d2c74ae51df7` 的 htmlunit 内核 JAR，使用原 `LEAFREADER_LEGADO_KERNEL_JAR` 或忽略目录约定。原 GPL/Apache/MPL、NOTICE、修改记录和逐文件来源继续随模块保存。其二进制对应源码仍未独立重建；desugar NIO 的精确源码映射也未因此完成。

公开源码中的自写黄金数据只进入 unit-test resources，不进入 main assets。未传外部实验属性时，自写端口测试可用本仓实际 Android kernel 的主机回放，黄金结果的 SHA 固定校验，不再必须依赖另一工作树；有配套实验属性时仍走独立 JVM 对照。额外四包/旧实验基线测试是本地验证扩展，不把私人语料带进仓库。

```text
./gradlew --offline --no-daemon --max-workers=1 \
  -Pkotlin.compiler.execution.strategy=in-process -PexperimentalWebBook=true \
  testDebugUnitTest testReleaseUnitTest lintDebug lintRelease \
  :app:compileDebugAndroidTestKotlin :app:mergeExtDexDebug \
  :app:mergeLibDexDebug :app:dexBuilderDebug :app:mergeReleaseAssets
```

在默认启用或发包前，仍需设备端隔离/资源与回收验收、全量标准请求与共享脚本语义、实际有授权来源对照，以及新适配器的封面/卷标题和完整搜索分页等映射。本轮没有用受控样本替代这些验收。
