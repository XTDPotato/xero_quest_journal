# 第 1 章　安装与第一次打开

**1 / 8** · [目录](README.md)

## 安装

1. 先核对游戏版本、加载器和 Java。Minecraft `1.21.1` NeoForge 的验证环境为 NeoForge `21.1.268` 和 Java `21`。其他版本查[版本矩阵](../porting-matrix.md)。
2. 从发行页下载对应的核心包和依赖包。Fabric 玩家还要安装同游戏版本的 Fabric API。先备份世界存档和 `config/xero_quest/`，再把旧版核心包和依赖包移出 `mods`。[0.3.0 下载](https://github.com/XTDPotato/xero_quest_journal/releases/tag/v0.3.0)
3. 把两份新 JAR 放入实例的 `mods`。开服时，在服务端和玩家客户端安装对应的一对文件。

### Forge 提示资源包无法加载

如果 Minecraft 1.20.1 Forge 启动时提示 `failed to load a valid ResourcePackInfo`，并且警告指向本模组的依赖包，请从发行页重新下载 `xero_quest_journal_libraries-forge-1.20.1-0.3.0.jar`，替换 `mods` 里的旧依赖包。修复后的依赖包仍使用 `0.3.0` 版本号，可用发行页的 `SHA256SUMS.txt` 核对文件。

## 新世界会看到什么

进入世界按 `J` 打开任务日志。新世界默认使用 `default` 任务书。空任务书会显示空列表。可以导入任务书、让管理员使用生成器，或按第五章创建第一条任务。

背包左上角也有进入任务、邮箱和主菜单的入口。按键被别的模组占用时，在 Minecraft 控制设置或本模组设置里修改相应键位。

下面是导入演示任务后的任务日志。左边选择任务，右边查看详情。

![任务日志中展示的演示任务](../images/neoforge-0.3.0/journal-current-zh-1920.png)

---

| 上一页 | 本章 | 下一页 |
| :--- | :---: | ---: |
| [← 封面与目录](README.md) | 第 1 章 / 共 8 章 | [第 2 章　游玩任务 →](02-play.md) |
