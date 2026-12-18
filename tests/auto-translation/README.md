# 自动翻译回调回归测试

运行：`python tests/auto-translation/run.py`（需要 JDK 17+ 与 Python 3）。

测试从生产 TranslateController.java 提取并编译实际请求队列、回调包装、失效与取消方法；网络、UI调度和源快照接口使用可控替身。可手动重排HTTP、Telegram、替代翻译和摘要响应，覆盖编辑、同ID替换、语言及提供商切换、单消息清除、加载状态代次、账号退出及账号隔离。活动内容快照sourceVersion与固定原文快照originalPayloadVersion的序列化由inline-translation测试覆盖；本测试验证二者在自动请求中的使用，并包含展示状态不同的合法别名对象和取消同步回调的回归用例。

删除回归还覆盖持有对象与当前消息别名的deleted标志、HTTP/Telegram/AI摘要迟到响应、账号与频道范围内的messagesDeleted通知、定时消息删除隔离、队列内单消息移除，以及旧代次不得清除新请求加载状态。

别名本地源回归直接抽取并执行生产InlineTranslationController.canCopyTranslationPayload，模型与序列化编码使用替身。覆盖当前别名的非空摘要文本/实体、转写文本/完成状态/非零ID冲突（HTTP、原生与AI摘要回调），并验证不同展开状态、缺源别名与未知转写ID仍可合法提交。

编译文件在本目录临时子目录中生成并自动清理。此测试不是Android应用构建，也不发送真实网络请求。
