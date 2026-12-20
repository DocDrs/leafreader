# Legado 接入说明

栖页复用 Legado 3.26101819（a7d37f1707a70a459ad708f4fe79341d1e42d716）的规则解析代码，不替换栖页的界面、书架、阅读进度、离线缓存或 BookHub 登录。

- 默认构建包含 `legado-core`。保留已支持的 v1 规则及身份；新加入的声明式解析通过独立模块提供。导入只进行规则检查，不会自动访问源站。实际阅读能力还依赖网站能否返回预期书目、目录和正文。
- 可选 `legado-webbook` 编译固定的官方 WebBook 调度与搜索、详情、目录、正文阶段。使用 `-PexperimentalWebBook=true` 构建，需要模块许可说明中锁定的脚本运行时 JAR；不会因开启编译开关而自动授权导入的程序。当前的 Android 测试走隔离进程，测试数据为自写夹具。
- 不附带私有书源及数据。不支持原版登录宿主、任意脚本、私网目标或把 BookHub 会话交给 Legado。

默认单测：`./gradlew :app:testDebugUnitTest`。隔离路径需另在 Android 系统运行 instrumentation；主机单测不能替代实际隔离，也不能证明实站可读率。

原始文件、固定版本、哈希及本地适配见 `legado-core/NOTICE.md`、`legado-webbook/NOTICE.md` 及 `THIRD_PARTY_NOTICES.md`。
