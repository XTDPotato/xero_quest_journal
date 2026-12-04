# Minecraft 版本和加载器

下载时同时核对三个值：Minecraft 版本、加载器和模组版本。联机时，两端使用对应的同一对核心及依赖 JAR。

| Minecraft | 加载器 | Java | 0.3.0 进度 |
| --- | --- | --- | --- |
| 1.21.1 | NeoForge 21.1.268 | 21 | 已发布，已用于中文界面截图 |
| 1.21.1 | Fabric | 21 | 想法测试版，通过成品客户端、六页设置和专用服务端启动检查 |
| 1.20.1 | Forge 47.4.23 | 17 | 想法测试版，成品已启动并进入单人测试世界。完整功能与联机待验证 |
| 1.20.1 | Fabric 0.16.10 | 17 | 想法测试版，成品已进入单人世界，通过聊天收发和六页设置检查。专用服务端通过初始化检查，多人流程待验证 |
| 26.1–26.3 | NeoForge / Fabric | 25 | 移植中，仍需适配新版界面、存档和渲染 API |

Fabric 需安装对应 Minecraft 版本的 Fabric API。正式可用的附件以本版发行页为准。

[Fabric 1.20.1 聊天实测截图（1920×1080，界面尺寸 3）](images/ported-0.3.0/fabric-1.20.1-world-chat-1080.png)

[0.3.0 安装包](https://github.com/XTDPotato/xero_quest_journal/releases/tag/v0.3.0) · [安装教程](book/01-install.md)

## 开发者构建

```powershell
# Java 21
.\gradlew.bat build
.\gradlew.bat -p platforms/fabric/1.21.1 build

# Java 17
.\gradlew.bat -p platforms/forge/1.20.1 build
.\gradlew.bat -p platforms/fabric/1.20.1 build
```

顺序构建两个 1.20.1 工程，Fabric 的旧版源码转换会调用 Forge 工程。26.x 的工程入口见 [平台开发目录](../platforms/README.md)。

## 历史版本记录

0.2.7 曾提供 1.21.1 NeoForge、1.21.1 Fabric、1.20.1 Forge 和 1.20.1 Fabric。查找旧版安装包或历史验证时，可使用对应版本的记录。

[0.2.7 发布说明](releases/0.2.7.md) · [0.2.7 验证记录](release-verification-0.2.7.md)
