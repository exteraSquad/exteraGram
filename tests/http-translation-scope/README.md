# HTTP 翻译取消作用域：真实 Kotlin 回归测试

## 运行

在仓库根目录执行：

~~~text
python tests/http-translation-scope/run.py --repeat 2
~~~

可用重复的 --case 参数只运行指定用例，例如：

~~~text
python tests/http-translation-scope/run.py --case pre_registration_lifecycle --case late_chat_callback --repeat 2
~~~

需要 PATH 中的 java、javac，以及本机 Gradle 缓存中的 Kotlin 2.3.20 编译器和它的既有依赖。可通过 --cache 指定缓存根目录。已实跑环境为 Java 23.0.2、Kotlin 2.3.20、JVM 编译目标 17；不下载依赖、不调用 Gradle、不访问网络。

## 实际编译范围

测试直接将以下生产源码的原路径交给编译器，不提取方法、不复制实现、不用测试版本替换取消逻辑：

- core/TranslationScope.java（javac --release 17）
- core/TranslationDispatcher.kt
- ChatTranslator.kt
- FormattedTranslation.kt
- core/HttpTranslator.kt
- core/BaseTranslator.kt
- core/ProviderLimits.kt
- core/TranslationError.kt

Python 运行器只读取生产源码以计算 SHA256，创建临时依赖桩、临时类输出目录并启动编译/测试。前后源码 SHA256 不一致时整个运行失败。每个用例运行在独立 JVM 中，避免单例 gate、缓存与账号代次相互污染。所有临时文件由 TemporaryDirectory 清理；仓库中不生成编译产物。

## 确定性模型与覆盖

运行真实调度器、真实 ChatTranslator 缓存/分块/聚合、真实 FormattedTranslation 作业登记/准备/结束逻辑、真实 TranslationScope 的匹配和账号代次。

Android 主线程投递、全局队列和单调时钟由显式可推进队列替代；没有 sleep、实时计时或网络。主线程总是排队这一点与真实 AndroidUtilities.java 的 runOnUIThread（3057 行附近的 Handler.post）一致。HTTP 调用由受控传输桩保留，测试显式投递成功、失败或取消后的迟到成功回调；取消不会自动释放未完成 HTTP 调用，用来检查共享并发限制。

21 个用例覆盖：

- 同 dialog 不同 account 的运行与队列取消隔离，同 account 的 AUTO/INLINE/MANUAL 取消隔离。
- cancelAutoAccount 跨对话、cancelAccount 全用途及账号重用、真正全局 cancelAll。
- 同服务商不同实例跨账号/用途共享并发 gate，不同服务商 gate 独立；取消后仍保留实际未终止的并发占用。
- 服务商全局最小启动间隔、429 冷却、重试排队被取消且不重发。
- buildRequest 与 call 附着之间的取消，旧 API 捕获 selectedAccount 且归为 MANUAL。
- FormattedTranslation 准备队列、分块聚合、最终主线程交付前取消。
- HTTP 已完成但主线程回调未交付的取消、缓存命中排队回调的账号注销。
- FormattedTranslation 首次主线程登记前的账号注销、单对话自动取消、账号自动取消和全局取消。

## 初始生产版本上的实际结果

2026-11-30 执行两轮：42 次独立 JVM 用例运行，28 通过、14 失败，退出码 1。每轮同样是 14 个通过、7 个失败；生产 SHA256 前后不变。失败被严格保留，没有 expected-failure 标记或降级通过。

三类已向 lead 报告的生产缺陷：

1. late_chat_callback 与 late_dispatcher_lifecycle：网络完成后真实 Dispatcher.finish 已移出 running，并在排队主线程前捕获 cancelled。此后 cancelAuto/cancelAccount 漏掉待交付作业，实际回调 error=null、values=[translated:...]。
2. cached_chat_lifecycle：真实 ChatTranslator 缓存命中排队主线程后 cancelAccount，缓存路径缺少作业/账号代次守卫，仍成功交付。
3. pre_registration_lifecycle、pre_registration_auto、pre_registration_auto_account、pre_registration_global：真实 FormattedTranslation 在首次主线程 lambda 内才创建 scope 和登记 job，登记前的取消看不到任务，账号代次也在注销后重新捕获，旧请求继续发出 HTTP。

初始编译输入关键 SHA256：

~~~text
TranslationScope.java    b7a4b39116a4a0302ed05e7a184686aadaa74c1671e3c2c14750f19e1a9ac4b6
TranslationDispatcher.kt d2a5c2bda51cfb0f0c95f73db261b99e367607344978d43609d571d6b7d2eab0
ChatTranslator.kt         130789e0d45bd1b576658582576f24b2357df976474975eff9369e3fc2e2e15b
FormattedTranslation.kt   ffa58da069b82f13b95f4ea72d492f47985833e237c7a40239e0c2fdb2942dc5
~~~

## 修复后的验收结果

2026-11-30，task-8 生产补丁落盘后，保持 run.py 与 ScopeHarness.kt 原样，按原命令先后执行：

1. 原七项失败回归各两轮：14 通过、0 失败，退出码 0；编译成功，生产 SHA256 前后不变。
2. 全部 21 项用例各两轮：42 通过、0 失败，退出码 0；重新编译成功，生产 SHA256 前后不变。

全套每轮逐项通过及断言数如下，两轮输出一致：

~~~text
scope_identity                 PASS 10
queued_running_accounts        PASS 36
purpose_isolation              PASS 19
auto_account_dialogs           PASS 22
account_lifecycle              PASS 30
global_provider_gate           PASS 48
cancel_during_build            PASS 10
retry_queue_cooldown            PASS 13
formatted_preparation          PASS 14
formatted_finish_ui            PASS 10
formatted_multi_chunk          PASS 11
legacy_manual_scope            PASS 11
global_cancel_all              PASS 26
late_chat_callback             PASS 9
cached_chat_lifecycle          PASS 14
pre_registration_lifecycle     PASS 10
provider_interval              PASS 18
late_dispatcher_lifecycle      PASS 9
pre_registration_auto          PASS 14
pre_registration_auto_account  PASS 14
pre_registration_global        PASS 15
SUMMARY: 42 passed, 0 failed; production SHA256 unchanged
~~~

全套每轮 363 个断言，两轮共 726 个断言。原先七项失败全部原样转为通过。只读审查确认服务商 gate 仍按 translator.javaClass.name 全局共享；待主线程交付的调度任务保持可取消并在实际交付时检查账号代次；缓存结果与格式化翻译首次投递前的作业也纳入作用域生命周期。

本次验收的关键源码及测试 SHA256：

~~~text
TranslationScope.java    b7a4b39116a4a0302ed05e7a184686aadaa74c1671e3c2c14750f19e1a9ac4b6
TranslationDispatcher.kt 27edab24b4ae75e8d9ac4b8445ded45a455909c9c73f585e9200649977481c79
ChatTranslator.kt         ed5b645eb3d4b5114685088028740a78bb1ca9e49d1b64f4cc1b5fb456d04421
FormattedTranslation.kt   477cba611ad141d84a53650a7c52942fb797b5172cec1d98e6ce03fde505d656
ScopeHarness.kt           a06075595b123aca9dd79ccf01003a7743801fba437def29dedb0827b8ce5291
run.py                    b3f256c0475d11230945a64a9edabea08e231e5cf77c9f6756bd03a611ef8e27
~~~

## 明确边界

这是生产作用域和调度逻辑的 JVM 编译/行为回归，不是完整 Android 构建或真机测试。OkHttp 的线协议、真实服务器解析、Android Looper 多线程调度、UI、TL 序列化和富文本实体/HTML 往返没有在这里验证。HTML 解析和实体序列化桩会直接抛错，避免误把未覆盖路径当作成功。测试全部走无实体文本，仍运行真实 FormattedTranslation 管线及其作用域守卫。

本目录的写入范围只有测试与说明；本验证任务始终将所有生产文件保持只读。生产修复由 task-8 负责人完成，本任务以未修改的测试断言重新编译并验收。
