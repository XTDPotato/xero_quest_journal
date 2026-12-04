# 第 6 章　任务书、章节与自动生成

**6 / 8** · [目录](README.md)

## 选择任务书

进入编辑模式后，在任务总览标题旁打开**选择任务书**。输入名称搜索，或新增一本。右键可以重命名或删除，预览可以查看书的内容。

选中后点**确定**，选择应用到当前世界或当前服务端。勾选下发即可同步在线和以后加入的玩家。默认书的任务和逸闻分别在 `config/xero_quest/_quests/default/quest_groups/`、`config/xero_quest/_quests/default/anecdotes/`。

## 扩展任务内容

- 用生成器按已加载的模组、配方、进度和维度等来源生成任务。发布前核对候选与前置关系，给生成的任务选择适合难度的奖励战利品表。
- 在旅行历程里编辑章节与选中音效。配置某个标签后，每次切入该标签播放一次该音效。
- 在逸闻界面编辑记录和奖励。向导笔记可在总览右上角新建并调整位置。需要先解锁的条目可用节点或命令触发，例如 `/xero_quest guide_note unlock first_guide @s`。

![旅行历程章节编辑](../images/neoforge-0.3.0/journey-appearance-zh-1920.png)

![向导笔记保留原界面作为底层](../images/neoforge-0.3.0/guide-notes-people-1080.png)

更多筛选方法见[自动生成与模板库](../generation-and-template-library.md)。

---

| 上一页 | 本章 | 下一页 |
| :--- | :---: | ---: |
| [← 第 5 章　做第一条任务](05-first-quest.md) | [目录](README.md) · 6 / 8 | [第 7 章　节点和脚本 →](07-automation.md) |
