# Legado_Max 开发文档

本目录集中存放本项目的开发记录、功能设计、页面审查、路线图和用户使用说明。它位于仓库根目录，打开 GitHub 代码首页即可找到。

> **状态口径：** 文档中的“已实现”不等于“已验证”。功能状态以指定分支的代码、自动化结果、构建产物和真机反馈为准。

## 从这里开始

- [项目状态与开发约定](development-record/PROJECT_STATUS.md)：目标分支、兼容边界、验证要求和协作约定。
- [历史改造记录](development-record/CHANGE_HISTORY.md)：按功能领域整理已确认的代码改动。
- [App 开发路线图](roadmap/APP_ROADMAP.md)：当前优先级、待办、暂缓事项和范围边界。
- [全 App 黑金视觉改造总纲](roadmap/APP_VISUAL_REDESIGN_BLACK_GOLD.md)：记录全 App 页面范围、设计系统、实施阶段、功能保留原则和验收标准。
- [全 App 黑金视觉改造 Phase 0 审计报告](roadmap/APP_VISUAL_REDESIGN_PHASE0_AUDIT.md)：记录当前仓库页面结构、主题架构、主导航形态、风险和审计进度。
- [用户使用手册](user-guide/README.md)：安装、备份、书源、发现、搜索、作品详情和播放器说明。
- [书源制作指南](user-guide/书源制作指南.md)：区分当前已实装与规划中接口，说明 JSON/纯 JS 书源入口、参数、返回结构和兼容要求。

## 功能设计与页面审查

- [统一作者系统设计](development-record/UNIFIED_AUTHOR_SYSTEM_DESIGN.md)：统一作者/演员人物模型、书源人物能力声明、人物目录、详情页及旧书源兼容。
- [作品详情与作者/演员资料页盘点](development-record/PAGE_AUDIT_WORK_AND_AUTHOR.md)
- [发现页盘点](development-record/PAGE_AUDIT_DISCOVERY.md)
- [搜索页盘点](development-record/PAGE_AUDIT_SEARCH.md)
- [视频播放器盘点](development-record/PAGE_AUDIT_VIDEO_PLAYER.md)
- **[磁力中心优化主计划](development-record/MAGNET_CENTER_OPTIMIZATION_MASTER_PLAN.md)**：磁力中心后续开发的唯一执行依据，包含分支边界、五批固定顺序、P0 稳定性、速度、边下边播、列表体验、数据性能、量化验收和每批验证记录。后续磁力中心代码修改必须先对照并同步更新此文档。
- [磁力中心与 BT 下载管理功能规划](development-record/MAGNET_CENTER_AND_BT_DOWNLOAD_PLAN.md)：统一记录磁力资源、下载管理、观看记录、下载中边下边播、数据安全规则、架构约束与分阶段验收标准。
  - 当前进度：上一版边下边播已真机起播；磁力中心第一版（资源/下载/记录、直接下载、观看续播）已实现并构建成功，真机发现添加资源后等待元数据回归（宿主误挂起），已修复并推送 PR #7，待重新构建与真机复测。详见规划文档第 0 节状态整理。
- [搜索与新版书源能力待办](roadmap/SEARCH_AND_SOURCE_CAPABILITIES_BACKLOG.md)
- [作品封面双角标字段接口归档](archive/作品封面双角标字段接口.md)：`coverBadge` 分类角标与 `duration` 视频时长字段的来源、返回结构、展示约定和验证状态。
- [分支与 main 差异盘点（2026-12-24）](development-record/BRANCH_AUDIT_2026-12-24.md)

## 目录说明

- `development-record/`：项目状态、历史记录、页面审查和专项设计。
- `roadmap/`：跨模块路线图与能力待办。
- `user-guide/`：面向使用者的操作说明。

## 架构、规范与技术资料

- [架构文档索引](architecture/README.md)：模块架构、专题设计、日志体系和测试验证方法。
- [项目级开发规范](project-rules/README.md)：协程、Repository、API 兼容、Compose、测试、构建与 CI 规则。
- [MCP 接口手册](MCP_API.md)：原生 MCP 服务、工具清单与协议说明。
- [架构决策记录](adr/0001-ui-file-organization.md)：已接受的架构决策。
- [Git 提交规范](git-hook/commit-spec.md)：提交格式、反例与常见问题。
- [帮助文档同步机制](help-doc-sync/pre-commit-hook自动运行机制.md)：代码与 App 内帮助文档的同步门禁。
- [历史归档](archive/)：已完成或不再作为当前方案执行的历史计划、分析与旧资料。

权限、离线缓存、Superpowers 等专题资料也保留在本目录对应子目录中。

## 文档状态约定

| 标记 | 含义 |
|---|---|
| 已实现（代码确认） | 当前指定分支代码中能找到实现，不代表已通过真机验收 |
| 已验证 | 有明确的构建、自动化测试或用户真机反馈证据 |
| 部分实现 | 只完成部分流程，或存在已知缺口 |
| 规划中 | 尚不能作为现成功能使用 |
| 已撤回/不再采用 | 历史上做过，但当前分支已回退或明确停止 |
| 待核实 | 需要继续检查代码、构建记录或真机表现 |

## 文档维护原则

1. 不把聊天中的设想写成已实现功能。
2. 不把编译通过写成真机验证通过。
3. 不把某个开发分支的功能误写成 main 已有。
4. 普通旧书源必须保持兼容；新增书源能力应尽量可选。
5. 文档和代码不一致时，以当前目标分支代码为准，并修正文档。

## 目录说明

- `development-record/`：项目状态、历史记录、页面审查和专项设计。
- `roadmap/`：跨模块路线图与能力待办。
- `user-guide/`：面向使用者的操作说明。
- `architecture/`：长期架构说明与验证方法。
- `project-rules/`：项目级强制规范与工程配置手册。
- `archive/`：历史方案与归档资料。
- `adr/`：架构决策记录。
- `git-hook/`、`help-doc-sync/`：Git 工作流与文档同步机制。
