# 原位翻译状态与页面同步回归

从仓库根目录运行，要求 PowerShell、JDK 17+：

```powershell
pwsh -NoProfile -File tests/inline-translation/run.ps1
```

运行前应检查 `java -version` 和 `javac -version`。本次在 Java 23.0.2 上使用 `javac --release 17` 编译。脚本沿用进程的 PATH，不修改系统环境。

## 实际验证内容

- 直接编译生产 [InlineTranslationController.java](../../TMessagesProj/src/main/java/com/exteragram/messenger/translator/InlineTranslationController.java) 与 [InlineTranslationState.java](../../TMessagesProj/src/main/java/com/exteragram/messenger/translator/InlineTranslationState.java)。
- 从生产 [TranslatorUtils.java](../../TMessagesProj/src/main/java/com/exteragram/messenger/translator/TranslatorUtils.java) 提取实际语言缓存字段与方法，编译进入临时测试包装类。
- 从生产 [ChatActivity.java](../../TMessagesProj/src/main/java/org/telegram/ui/ChatActivity.java) 提取实际 `copyTranslationPayload` 方法，结合真实控制器的兼容性检查编译。提取边界缺失时脚本失败。
- Android、网络、调度、消息模型与序列化依赖使用测试替身，受控完成成功、失败、超时、编辑、注销和迟到回调。
- `FormattedTranslation` 回调替身的结果列表使用与真实 Kotlin 回调一致的 `List<? extends TL_textWithEntities>` 协变泛型。该模型在修复前复现 Android Java 编译错误；生产控制器只读结果参数改为接受协变列表后，185 项检查再次通过。

## 本次实跑结果

退出码 0，共 185 项检查：控制器 79、状态机 44、语言缓存 29、页面载荷复制 33。

控制器检查包含显式显示原文的保持、目标语言和服务商变化、账号与消息隔离、请求去重、失效回调、摘要与语音转录、相册说明来源、结构化实体、文章服务商能力、空文章结果拒绝，以及超过 500 条历史后的显式选择保持。

页面复制检查覆盖缺失摘要／转录源补齐、非空不同源拒绝、转录完成标志与标识检查、原文及编辑版本检查、账号／对话／消息身份、各实例展开标志独立，以及普通／强制更新标志传递。

## 证据范围

`MessageObject.updateTranslation` 在此套件中是记录调用次数与 force 参数的替身。33 项页面检查证明生产复制方法的守卫和赋值行为，不能证明 Android 原生排版、气泡高度、滚动稳定性或视觉效果。序列化替身也未覆盖全部真实 TL 字段。本套件不调用真实翻译服务，不构建 APK。

编译输出与提取的包装源码写入系统临时目录 `exteragram-inline-translation-tests`，脚本不会改写生产源码。
