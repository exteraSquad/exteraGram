# 原位翻译与无引用复读：实现及验证记录

## 已实现行为

原位翻译由消息长按菜单或既有翻译手势进入，结果写入独立翻译字段，并通过原生消息更新链重新计算正文／说明及气泡布局。显示原文是按账号、对话、消息保存的显式选择；回收重绑、同源消息实例和历史缓存修剪保持该选择。摘要和语音转录分别维护源与译文，展开状态不随译文复制。异步结果检查账号生命周期、源版本、请求代次、目标语言和服务商；删除、编辑、取消后的旧结果不再写回。

无引用复读作为默认可见的独立菜单操作，向当前群／话题立即发送原始服务器消息。使用现有转发链的 `drop_author=true` 与 `drop_media_captions=false`，保留原始媒体、说明及实体；整组相册按消息 ID 排序一次发送。操作捕获账号、目标、话题根与源版本，回调前重新检查上下文和权限，防止重复回调发送。普通发送直接执行；付费消息沿用既有付费确认。输入框草稿、编辑、回复和引用状态不作为新发送的回复目标。受保护内容及不支持安全去归属的内容不提供该操作。

## 可复现本地检查

从仓库根目录执行，先确认 PATH 中的 Java、javac 为 JDK 17+。本次实跑使用 Java 23.0.2；HTTP 套件使用本机既有 Kotlin 2.3.20 编译器缓存与 JVM 17 目标。

```text
pwsh -NoProfile -File tests/inline-translation/run.ps1
python tests/auto-translation/run.py
python tests/java-syntax/run_scope.py
python tests/http-translation-scope/run.py --repeat 2
python tests/repeat-without-attribution/run.py
python tests/java-syntax/run.py
git -c core.autocrlf=true diff --check
```

本次结果：

- [原位翻译与页面复制](inline-translation/README.md)：185 项检查通过（79＋44＋29＋33）。
- [自动翻译](auto-translation/README.md)：84 项断言通过，包含删除、迟到响应和不同非空摘要／转录源的消息实例冲突。
- 账号／用途作用域：[运行器](java-syntax/run_scope.py)，10 项断言通过。
- [HTTP 取消与共享调度](http-translation-scope/README.md)：21 个用例各两轮，42 次通过、726 项断言、0 失败；七个真实 Kotlin 源文件及真实 Java 作用域源码参与编译。
- [无引用复读](repeat-without-attribution/README.md)：77 个用例、146 项断言、0 失败。
- [Java 语法解析](java-syntax/README.md)：8 个生产文件，语法错误 0；不解析 Android 类型。
- 本地化资源：中英文 2 个 XML 均解析通过，4 条新增字符串唯一且非空。
- Git 空白检查：按当前 CRLF 工作区解释执行上述命令，退出码 0；未修改 Git 配置或批量改写换行。

独立复核已检查显式选择保持、同源／不同源消息实例同步、服务商能力、空文章结果和较长历史。最后新增的页面复制套件及自动回调源兼容性检查直接提取生产方法，实际布局调用仍由替身记录；各套件的模拟边界详见子目录说明。

## Android 构建结果与限制

已分别尝试 Lite 与 Full 的 arm64 Debug 构建：

```text
bash ./gradlew --no-daemon --offline --console=plain --max-workers=2 :TMessagesProj:assembleLiteArm64Debug
bash ./gradlew --no-daemon --offline --console=plain --max-workers=2 :TMessagesProj:assembleFullArm64Debug
```

最初两项离线构建均在配置阶段失败，退出码 1。首个错误位于 [应用构建配置第 110 行](../TMessagesProj/build.gradle)：`BaseFlavor.buildConfigField` 的 `value` 为 null，对应缺失的 `APP_ID`。实际密钥读取位置是仓库根目录 `API_KEYS`，不是 `local.properties`；后者用于 SDK 路径和可选的 `python.build` 等本机配置。`APP_HASH` 在 `API_KEYS` 中需要带双引号，以生成 Java 字符串常量。凭据值不写入本记录。

2026-12-03 用户补充凭据后，已整理被 Git 忽略的 `API_KEYS`，为空缺的 Maps 密钥保留空资源值，生成本地 Android 测试签名，并使用本次进程的 JDK 23.0.2 重试 `:TMessagesProj:assembleLiteArm64Debug`。NDK 29.0.14206865 已实际安装；SDK 平台 API 37 与构建工具 36.0.0 可用。CMake 首次失败指出原生子模块未初始化，随后按仓库锁定提交补齐 18 个必需子模块及 QuickJS 嵌套依赖。

主应用真实 Java 编译发现 Kotlin 回调返回协变列表、Java 接收方法要求不变列表的类型错误；已将只读结果参数改为 `List<? extends TL_textWithEntities>`，并使回调测试模型与真实 Kotlin 接口一致。修复前测试复现同一编译错误，修复后 185 项原位翻译检查通过。

最终 `:TMessagesProj:assembleLiteArm64Debug` 构建成功，退出码 0，耗时 8 分 35 秒；292 个任务中 23 个执行、269 个复用已有结果。已生成并核验 arm64 Lite 测试安装包，大小 77,032,001 字节。包名为 `com.exteragram.messenger`，版本 `13.2.2`，版本号 `73035`，架构 `arm64-v8a`，最低 Android API 24，目标 API 36。

Android SDK 的 `apksigner verify --verbose --print-certs` 退出码 0，APK Signature Scheme v2 校验通过，签名者为本地 Android Debug 测试证书。文件 SHA-256：

```text
aae91b234cda092d743f0c5fb087de0688d9b6c008d611854591ee0d287ebe2c
```

最终构建日志、产物元数据及 Android SDK 校验输出保留在本机的构建输出目录，不纳入源码提交。Lite 版包含本次两项功能，不包含 Full 版的 Python 插件运行环境。测试签名与官方签名不同，不能覆盖安装签名不一致的现有版本。Full 版未在补齐配置后重新构建。

2026-12-03，使用者反馈本次测试安装包的原位翻译和无引用复读主流程均正常。该反馈未包含以下边界场景的逐项测试记录；本地替身测试也不等同于设备上的排版、媒体显示或端到端服务验证。

## 正式发布前的手动复验建议

- 翻译完成后切换显示原文，滚动离屏再回来、退出聊天再进入，确认显示选择和原始内容保持正确。
- 翻译请求尚未完成时取消、编辑或删除消息，以及切换聊天或账号，确认迟到结果不会覆盖错误的消息。
- 检查长文本、链接、文字样式、表情、媒体说明和相册，确认原文实体、媒体与说明保留，布局正常。
- 在群组和话题中复读单条消息及整组相册；输入框已有草稿、回复或引用时，确认内容发到当前目标且不会携带错误的回复关系。检查禁止转发或没有发送权限的场景。

本地凭据、签名密钥、安装包、构建日志及工具状态不纳入源码提交。

源码与测试发布在 Fork 的功能分支：<https://github.com/sxxsxsg/exteraGram/tree/feature/inline-translation-repeat>。该分支基于上游提交 `b4d852f4`，仅新增本次两项功能、回归套件与本文档；不包含任何凭据、签名文件或构建产物。
