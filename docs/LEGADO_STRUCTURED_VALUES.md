# Phase16：对象返回、列表映射与有界共享库

日期：2026-12-02。本地实验分支；未发 APK、未推送。默认产品仍不包含或启用 `legado-webbook`。

## 实际接线

固定 Legado Android `3.26101819` / `a7d37f1707a70a459ad708f4fe79341d1e42d716` 的 WebBook、BookList、BookInfo、BookChapterList、BookContent 与 AnalyzeRule 继续执行。新增 first-party `RuleDataCodec`，替换 DTO 边界上以前按标量/普通 Gson 集合返回的窄路径。`result`、结构化 `src`、脚本输出现在支持纯对象、数组、嵌套值，交回原解析器时保留 `NativeObject` / `NativeArray` 分派，避免误进 Gson LinkedTreeMap 的首键提取分支。

只传值，不传对象能力：字符串、有限数值、布尔、null、对象和数组。拒绝函数、DOM/Java 对象、getter/setter、循环、定制原型、原型敏感键和数组额外可枚举属性。不保留引用别名、原型、访问器或 undefined/hole 的区别；后两者规范化为 null。原始文本/键合计上限 512 KiB，转义 JSON 上限 1 MiB；深度 16、节点 8192、每数组 1024 项、每对象 64 键。仍使用原来的 48 KiB 单消息/8 KiB 分块/2 MiB 逻辑信封；原有 512 KiB 正文回归通过，不因 JSON 转义膨胀把原限制缩小。各上限同时适用：极端转义、结构化文档和重复字段仍可能先达到 2 MiB 信封或文档子限额，会明确拒绝而非截断；没有证明任意 512 KiB 字节组合都能完整穿过。

`BaseBook` 元数据、章节元数据和结构化文档经白名单只读字段进入脚本；没有 Room、Context、File、网络客户端或 BookHub 会话。java.getString/getStringList 仍经既有受限回调和固定选择器处理原文档。

## 闭包与阶段

复用固定上游 ScriptBindings 的 `chainTo` / `globalThis`，库在独立父作用域初始化，阶段在新子作用域执行。受审查内联库可以在同连接、同来源、同书之间保留自己的闭包；普通阶段 var 不泄漏到下一阶段。来源/连接 nonce/书 URL 哈希/库共同决定作用域，最多 16 项、闲置 10 分钟失效。不同来源即使相同 URL/库也不共用。搜索和书籍使用不同作用域；原版显式变量复制仍工作，但不迁移搜索的任意闭包堆。

这是更保守的来源/书籍隔离，不是照搬原版仅按库内容复用全局父作用域。闭包只存在活进程：连接重建、进程回收、轮换、LRU/TTL 淘汰会重置；不承诺持久化。显式 JSON 变量继续走现有事务与缓存。任一脚本/完整阶段失败会丢弃受影响库作用域、恢复原显式状态；不能序列化回滚任意闭包堆。所有本次暴露的宿主回调在求值结束立即吊销；闭包抓住旧 java 再调用会失败，不能写入脱离事务的旧状态。

API 26–28 现有普通隔离绑定每阶段一次性回收，因此闭包不能跨阶段保留。API 29+ 命名连接的留存逻辑已用主机模型验证，尚未实机验证；没有改变旧系统的安全绑定策略。

未知社区脚本仍不执行。实验运行必须同时匹配已审核的完整定义与精确程序/库哈希。普通 `java.ajax` 不在通用能力内；仅保留原有自写 `/aux` 夹具回调。远程库、jsLib URL 映射、登录/浏览器、任意宿主/文件/网络和跨源凭据仍不开放。

## 验证入口与限度

`StructuredEngineUiTest` 从真实 ReaderApp 设置导入 JSON，切换找书、搜索中文带字面 `+`、加架、直接打开原生正文、翻页、退出/重建并断网续读。`StructuredEngineTest` 并行调度同域不同源的两本书，验证对象列表、嵌套 JSONPath、详情对象到 TOC、共享库计数、多页正文及下一章边界、整本缓存与 offset=137 冷启动零请求续读。另测旧宿主回调吊销、失败后作用域重建、300 项列表、恶意值与深度/尺寸拒绝。

独立主机对照使用 15 份校验固定原始核心类及原 ScriptBindings，输入同一套自写规则/响应，直接把原生 JS 对象/数组交给原解析器，完全不使用产品 RuleDataCodec/WebBookKernel。对照产物 `official-structured-reference.json` 是自写数据；测试逐字比较两本书的标题、作者、目录和合并正文。URL 安全解析辅助与产品同策略，不能把它说成完整上游 Android/网络独立对照。

所有新脚本与正文均为自写；没有执行语料脚本或请求社区实网。Robolectric 是主机验证，Binder 模型不是 OS 隔离证明。新增对象/闭包 instrumentation 用例；实验 Android 测试现共 9 项（隔离类 8 项、App 入口类 1 项），均只编译，尚未执行。

## 设备验收最短路径（尚未执行）

云工作机当前无 `/dev/kvm`、模拟器/系统镜像；剩余空间不足此前核实的官方解包体积（约 4.28 GB，另需下载/运行空间）。本轮未安装或启动模拟器。

可选下一步为 [Firebase Test Lab instrumentation](https://firebase.google.com/docs/test-lab/android/instrumentation-test) 的物理 Android 设备，避免本机 KVM。前置条件是用户授权的 Firebase/Google Cloud 项目、可用认证、核实免费配额和上传无秘密测试 APK 的授权。当前没有这些身份，也没有 gcloud；未启用计费或上传。官方 [配额页](https://firebase.google.com/docs/test-lab/usage-quotas-pricing) 说明 Spark 提供每日有限测试；应先核实项目实时配额，不升级付费。

获准后由对应提交、空 BookHub 默认值构建 Debug app/test APK（非私有签名版），确认不含语料、书籍、凭据和私有地址。先列实际可用机型/API，再按官方 [gcloud run](https://docs.cloud.google.com/sdk/gcloud/reference/firebase/test/android/run) 运行：

```sh
# 仅验收步骤；本轮未构建 APK、未上传或执行。
env -u LEAFREADER_DEFAULT_BOOKHUB_ORIGIN ./gradlew -PexperimentalWebBook=true :app:assembleDebug :app:assembleDebugAndroidTest
gcloud firebase test android models list
gcloud firebase test android run --type instrumentation --app APP_APK --test TEST_APK --device model=ACTUAL_MODEL,version=ACTUAL_API,locale=zh_CN,orientation=portrait --no-auto-google-login --timeout=10m --test-targets 'class app.leafreader.WebBookIsolationDeviceTest,class app.leafreader.WebBookAppDeviceTest'
```

先选实际存在的 API29+ 物理设备，验证隔离 UID、私有测试文件/网络拒绝、超时崩溃与重绑定、分块、对象列表及同连接闭包计数 1→2。旧 API26–28 对照期望每阶段计数重新为 1；不得把它当跨阶段支持。还需实际 ReaderApp 触控与冷启动，instrumentation 通过也不等于 743 定义可读。

## 兼容口径

保留 951 原条目 / 743 去重文字定义分母，168 非文字与 18 异常单列。默认静态可接受仍为 120/951、115/743、112 个计划；本轮复跑原导入器，相比 phase11 已接受项丢失 0；本轮没有给未知整源授予运行权限。新的静态 AST 边界分类是排查队列：没有发现已知宿主缺口不代表完整规则可运行，更不代表实网可读。未测试的结果形状、配额、动态分支、选择器、请求与生命周期仍须逐源核实。真实社区可读率未知，90% 目标未达成。本轮进展是实际完整自写链路的对象/列表与闭包能力，而不是增加兼容率分子。

最终验证：实验 Debug / Release 各579项（各130类），0失败/错误/跳过；主机25项通过。lint无错误（两变体合计8个已有类别警告），dex与9项设备测试编译通过，设备未执行。默认Release编译/清单/两变体资源/依赖复核通过，实验组件、内核和Hutool不进入默认构建。runtime中普通jsoup为1.18.3，书源HTML专用的重定位jsoup为1.23.2、XPath为2.5.3；两者仍分离，SourceHtmlParser兼容设置不影响EPUB/封面/OPDS。机器可读汇总见 `WEBBOOK_STRUCTURED_VALUES_VALIDATION.json`。
