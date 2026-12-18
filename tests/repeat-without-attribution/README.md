# 无引用复读提取回归测试

此目录只包含测试与说明，不修改生产代码。测试在临时目录编译和执行当前生产方法；不依赖 Android SDK 或 API_KEYS。

## 执行

在仓库根目录，用本次实际验证的 Java 23 工具链执行：

```bash
JAVA_HOME='C:/Program Files/Java/jdk-23' PATH='/c/Program Files/Java/jdk-23/bin':"$PATH" python tests/repeat-without-attribution/run.py
```

运行器优先采用 JAVA_HOME 下的 javac/java，否则使用 PATH。Java 23.0.2 编译器使用 --release 17。生成的 Java 源和 class 文件仅位于系统临时目录，结束后清理。

## 真实提取范围

- ChatActivity 的 getMessagesForRepeatWithoutAttribution、canRepeatWithoutAttribution、processRepeatWithoutAttribution，以及全部三个 forwardMessages 重载：共 6 个方法，逐字提取。
- 两个操作状态 Map 与 generation 字段从真实生产声明提取，避免手写状态再次过期。
- 新旧复读菜单的两个 if 块、新选项分发 case、真实选项常量，以及 ChatActivity 的 ActionRow 图标过滤 if 块。
- ActionRow 的 ActionItem 类、updateItems 和两个 isItemPresent 重载。界面按钮创建替换为记录 icon/tag 的小型替身，其余选择和去重逻辑来自真实源码。
- 原有复读分发仍调用 processRepeatMessage(false) 另作提取断言；未编译执行完整旧复读发送链。

## 已覆盖行为

1. drop_author=true、hideCaption=false、notify=true、立即发送参数；当前群、话题根消息、付费参数及 helper 参数透传；保留草稿与编辑区回复。
2. 相册集合快照、按服务器 ID 升序、原集合顺序不变、选择变化不改变待发集合；原文 caption 与展示翻译分离；重复 ID、跨来源会话、受限成员整体拒绝。
3. 私聊、频道、MonoForum、定时模式、非成员、群权限、禁止转发、未发送/删除/跨账号、一次性或受保护媒体、故事/付费媒体/服务消息过滤；贴纸、动图、GIF、游戏、图片、视频、音乐、语音、圆视频、文件、投票、待办和纯文本权限分支。
4. 同步免费确认（回调同步执行且返回 false）、异步付费确认（返回 true）、重复回调、确认中重复点击、1200ms 边界与主动再次复读、取消付费后的 30 秒释放、超时后的迟到回调、新旧 generation 和超时互不误清理、五秒历史清理。
5. 账号/群/话题切换、页面结束、删除、权限改变、原文/实体/媒体版本编辑时的付费回调二次校验；相册非首成员编辑和权限撤销、话题关闭；慢速模式在实际发送前重查。
6. 发送错误的异步 UI 清理保留复读编辑区；普通 forwardMessages 重载保留现有线程路由和原清理行为。
7. 新旧复读菜单同时存在，旧设置仅隐藏旧项，新项受真实权限守卫控制；实际 ActionRow 的图标去重可移除转发项而保留两个复读项，另验证四按钮容量和启用优先顺序。

## 实测结果

最终执行使用 javac/java 23.0.2；命令退出码 0：

```text
RepeatWithoutAttribution: 77 cases, 146 assertions, 0 failures
Production source integrity: unchanged (ChatActivity + ActionRow)
```

运行器对提取的两个生产文件逐字节核对执行前后内容，并打印 SHA-256：

- ChatActivity.java：351d98c695021f6841256505a94047b8ed2159c08ecd570cd857b91a9538b8f1
- ActionRow.java：167f3818928eddd16019d31b659b7085912b71665cebec9ac9804f049bf613a5

首次扩大夹具后曾有 Python 字符串转义和旧分发 case 匹配歧义，均已在运行器修复；随后通过真实提取编译和全部行为断言。上述结果对应当前修复后的测试，而非旧夹具结果。

## 验证边界

- Android 的 SystemClock、TextUtils、UI 队列、权限查询、MessageObject、AlertsCreator 和发送 helper 都是确定性替身；UI 的零延迟调用也排队，不伪装成立即执行，延迟任务通过虚拟时钟推进。
- InlineTranslationController.sourceVersion 是仅基于原文/实体/媒体版本的边界替身。这些断言证明 ChatActivity 确实在回调前后比较版本，不证明真实序列化指纹自身的完整性；真实指纹由 inline-translation 套件负责。
- 付费取消以“不调用确认回调”建模；实际弹窗、余额加载和用户取消事件没有 Android 真机验证。
- 只提取两个复读菜单块和图标过滤，未编译整个菜单构建函数、外层所有可见性分支、Android 布局或完整旧复读行为。
- 未执行 SendMessagesHelper 或 Telegram 服务端。断言验证到 helper 边界的参数和消息身份，不宣称端到端服务器请求、真实相册显示、网络付费扣款已通过。
- 环境没有 API_KEYS，未整包 Gradle 构建、安装 APK 或进行设备测试。提取器仅对当前明确目标定位，方法签名漂移或目标不唯一会明确失败。
