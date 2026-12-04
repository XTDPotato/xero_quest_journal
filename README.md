# Xero Quest Journal

Xero Quest Journal 是 Minecraft 的任务日志模组。玩家可以在游戏内查看任务、追踪目标、收取奖励和聊天。整合包作者可以在同一套界面里编写任务、编辑章节、配置奖励和连接事件节点。

**`0.3.0` 想法测试版 · Minecraft `1.21.1` NeoForge / Fabric，`1.20.1` Forge / Fabric**

[下载 0.3.0](https://github.com/XTDPotato/xero_quest_journal/releases/tag/v0.3.0) · [从第一章开始](docs/book/01-install.md) · [手册目录](docs/book/README.md) · [中文 1080p 图鉴](docs/current-gallery.md) · [文档中心](docs/README.md)

后续将继续优化和修复 Bug。其他加载器和 Minecraft 版本的进度见[版本矩阵](docs/porting-matrix.md)。

![简体中文客户端中的任务日志](docs/images/neoforge-0.3.0/journal-current-zh-1920.png)

## 安装和升级

1. 从发布页下载对应加载器的核心包 `xero_quest_journal-…jar` 和依赖包 `xero_quest_journal_libraries-…jar`。两个文件的加载器、Minecraft 版本和模组版本须一致。Fabric 还需安装对应的 Fabric API。
2. 备份存档和 `config/xero_quest/`，从实例的 `mods` 中移出旧版 Xero Quest Journal 核心包和依赖包。
3. 把这两个 JAR 一起放入 `mods`。联机时，服务端和玩家客户端都安装同一版本的两个包。
4. 启动游戏。新世界默认使用 `default` 任务书。空任务书会显示空状态，可以用编辑模式新建内容，或用生成器按当前整合包生成任务。

Minecraft 1.21.1 使用 Java 21，Minecraft 1.20.1 使用 Java 17。各平台的实测进度和历史安装包见[版本矩阵](docs/porting-matrix.md)。

## 玩家怎么用

| 想做什么 | 入口 |
| --- | --- |
| 浏览任务、搜索、领取奖励 | `J` 打开任务日志，选中任务查看目标和奖励。总览还提供旅行历程、传说任务、逸闻纪事和向导笔记。 |
| 追踪任务或一条任务线 | 选中任务后按 `F`，或点击详情中的追踪。专注模式会接续同组或有关联的后续任务。 |
| 看联机任务进度 | 任务详情右下角的好友图标。玩家完成数量按世界记录，队伍同步完成不重复计入个人排名。 |
| 看邮件、领取附件 | `F8` 打开邮箱。可以收藏邮件、查看奖励并单封或批量领取。 |
| 聊天、快捷短语、表情 | `Enter` 恢复上次会话。世界、所有和队伍频道各自保存记录，也可私聊、复制、撤回消息。自定义 PNG 表情由服务端同步。 |
| 查看资料、拍照和调整时间 | 背包左上角的主菜单。资料中可查看冒险等阶与世界等级。联机调整时间需超过半数同意。 |
| 调整主题、HUD 和动画 | `/xero_quest open settings`。八套预设配色，可按页或全部重置。弹窗、任务提示与邮箱有可视化时间轴。 |

## 作者和服主

有权限的玩家可运行 `/xero_quest edit_mode @s true`，然后在游戏内右键编辑任务、条件、奖励和章节。任务目标支持持有、累计获得、提交、击杀、互动、进度、地点和脚本。解锁图组织前置关系，事件图负责判断与动作。脚本编辑器内有可搜索的手册和示例。

| 工作 | 文档 |
| --- | --- |
| 切换任务书、同步玩家、配置 `{lang.xxx}` 文本，或解锁向导笔记 | [中文操作指南](docs/current-neoforge.md) |
| 按已加载模组的进度、配方、维度等生成任务，按难度配置战利品表 | [自动生成与模板](docs/generation-and-template-library.md) |
| 配置奖励、条件、战利品和邮件附件 | [奖励与条件](docs/奖励与条件配置.md) |
| 使用脚本、变量、事件图和结构预览 | [脚本参考](docs/javascript.md) · [事件节点](docs/trigger-conditions.md) · [结构与拼图](docs/candidate-selectors-and-jigsaw.md) |
| 发送或更新客户端模组 | [服主分发模组](docs/current-neoforge.md#服主分发模组) |
| 配置视频、扩展音频及 FFmpeg 下载 | [媒体和下载管理器](docs/媒体模组安装.md) |

房主可从主菜单向玩家发布一个 NeoForge 模组 JAR。玩家在下载管理器里确认、暂停、继续、取消或后台下载。「所有」频道显示每位玩家的进度和最终结果。

## 构建和验证

使用 Java 21 在仓库根目录运行 `.\gradlew.bat build`。核心和依赖 JAR 输出到 `build/libs/`，单个 JAR 的 3 MB 上限由构建检查。发布截图使用 **简体中文、原生 1920×1080、界面尺寸 3**。

[0.3.0 发布说明](docs/releases/0.3.0.md) · [测试说明](docs/testing.md) · [更新记录](CHANGELOG.md) · [MIT 许可](LICENSE) · [English index](README.en.md)
