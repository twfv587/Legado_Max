# Legado_Max 文档入口

本文档区分三类内容：**用户怎么用、项目实际改了什么、开发者如何安全地继续修改**。所有功能状态以对应分支的代码和验证结果为准；规划文件不代表功能已完成。

## 用户使用

- [用户使用手册](../DEVELOPMENT_DOCS/user-guide/README.md)：安装与备份注意事项、书源与订阅源、发现和搜索、作品/作者详情、播放器等操作说明。
- App 内置帮助：`app/src/main/assets/web/help/md/`，用于解释已有通用功能和规则。

## 开发与维护

- [App 开发路线图](../DEVELOPMENT_DOCS/roadmap/APP_ROADMAP.md)：跨模块待办、优先级、暂缓事项、范围排除和完成标准；实际开发前仍需确认目标分支与任务范围。
- [项目状态与开发约定](../DEVELOPMENT_DOCS/development-record/PROJECT_STATUS.md)：当前分支、功能状态口径、兼容原则、验证要求。
- [分支与 main 差异盘点（2026-12-24）](../DEVELOPMENT_DOCS/development-record/BRANCH_AUDIT_2026-12-24.md)：main 最新基线、开发分支关系、PR 合并边界和文档分支合并风险。
- [历史改造记录](../DEVELOPMENT_DOCS/development-record/CHANGE_HISTORY.md)：按功能领域汇总可从 Git 历史确认的改动，并标注证据与未核实事项。
- [页面盘点：发现页](../DEVELOPMENT_DOCS/development-record/PAGE_AUDIT_DISCOVERY.md)：发现 Tab、新旧版发现、分类、筛选与数据导航的代码审查记录。
- [页面盘点：搜索页](../DEVELOPMENT_DOCS/development-record/PAGE_AUDIT_SEARCH.md)：全局搜索、站内搜索、正文搜索、分页与筛选能力边界。
- [页面盘点：作品详情与作者/演员资料页](../DEVELOPMENT_DOCS/development-record/PAGE_AUDIT_WORK_AND_AUTHOR.md)：作品详情入口、作者作品获取、收藏与演员/作者双模型差距。
- [统一作者系统设计规格（提案）](../DEVELOPMENT_DOCS/development-record/UNIFIED_AUTHOR_SYSTEM_DESIGN.md)：统一人物概念、人物能力声明、目录接入、详情页与旧书源兼容方案；当前为第一版部分接入，仍待编译和真机验收。
- [页面盘点：视频播放器](../DEVELOPMENT_DOCS/development-record/PAGE_AUDIT_VIDEO_PLAYER.md)：播放器结构、控制能力、播放列表、缓存、重试与真机回归风险。
- [架构文档索引](architecture/README.md)
- [项目开发规范索引](project-rules/README.md)

## 文档状态约定

| 标记 | 含义 |
|---|---|
| 已实现（代码确认） | 当前指定分支代码中能找到实现，不代表已通过真机验收 |
| 已验证 | 有明确的构建、自动化测试或用户真机反馈证据 |
| 部分实现 | 只完成部分流程，或存在已知缺口 |
| 规划中 | 有设计/待办记录，尚不能作为现成功能使用 |
| 已撤回/不再采用 | 历史上做过，但当前分支已回退或明确停止 |
| 待核实 | 需要继续检查代码、构建记录或真机表现 |

## 重要原则

1. 不把聊天中的设想写成已实现功能。
2. 不把编译通过写成真机验证通过。
3. 不把某个开发分支的功能误写成 main 已有。
4. 普通旧书源必须保持兼容；新增书源能力应尽量可选。
5. 文档和代码不一致时，以当前目标分支代码为准，并修正文档。
