# Forge 1.20.1

Minecraft 1.20.1 的 Forge 工程使用 Java 17。构建会输出两个 JAR，核心包提供任务、命令和界面，依赖包提供 jsoup 与 Rhino。安装和更新时请同时更换两个文件。

在仓库根目录执行：

```powershell
.\gradlew.bat -p platforms/forge/1.20.1 build --no-daemon
```

`0.3.0` 成品通过 Forge 47.4.23 客户端启动和单人入世检查。详细功能与联机仍待验证。旧版本的 33 项回归结果在[历史验证报告](../../../docs/forge-1.20.1-verification.md)中。
仅构建平台启动骨架可使用 `-PbootstrapOnly`。

迁移差异和验证记录见
[`docs/forge-1.20.1-port-status.md`](../../../docs/forge-1.20.1-port-status.md)。
