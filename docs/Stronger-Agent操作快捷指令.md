# Stronger-Agent 操作快捷指令

本项目从过去开发微服务基础框架的经验出发，梳理哪些能力值得复用，逐步构建新的基础框架，并通过源码、实验和复盘学习微服务技术。**当前处于规划阶段**，可以从已有的日志组件、Redis Starter 或一段历史代码开始。

在本项目的 Agent 对话框中直接输入指令，每行一条。`<主题>` 表示必填内容，`[来源]` 表示可选内容，使用时去掉括号。指令只约定对话行为，不注册终端命令。讨论、引用和阅读本手册不会触发执行。终端里的 `cp` 仍是复制文件。

## 快速上手

| 我想做什么 | 在 Agent 中输入 | 会得到什么 |
| --- | --- | --- |
| 盘点当前框架 | `inventory` | 已实现、部分实现和仍待验证的能力及源码入口 |
| 回顾过去的做法 | `history 操作日志`，并附旧项目代码或文档 | 原始场景、调用链、解决的问题和遗留代价 |
| 判断是否值得迁移 | `compare Redis 序列化` | 历史方案与当前实现的对比、取舍和验证方法 |
| 规划一个组件 | `plan 日志 Starter` | 使用方、最小接入示例、组件边界、验收场景与开放问题 |
| 排定学习和开发顺序 | `roadmap` | 按依赖、复用价值和学习目标排列的候选阶段 |
| 开始设计评审 | `spec new verify-redis-switch` | 提案、增量规格与设计，等待确认 |
| 温习一个技术点 | `study Redisson 看门狗续期` | 原理、源码入口、对照实验和追问 |
| 了解今天还剩什么 | `today` | 有证据的进展、待确认项和下一步 |
| 检查当前改动 | `status` / `review` | Git 状态或按影响程度排列的评审意见 |
| 收尾并保存复盘 | `retro` | 本地学习记录、验证结论与后续问题 |

**第一次建议先发 `inventory`。** 如果只想讨论，继续用 `history`、`compare`、`plan` 或 `study`。这些指令默认在对话中输出，不改文件。想保留结论时再发 `doc <主题>` 或 `retro`。

## 1. 历史功能梳理与框架规划

来源可以是用户提供的历史仓库、提交号、类名、文档或故障描述。只读核对与当前主题相关的材料。缺少旧代码时，列出已知事实、个人回忆和待补证据，不把推测写成历史结论。对外可见的文档只保留可复用的经验和脱敏示例。

| 指令 | 执行内容 |
| --- | --- |
| `inventory [来源]` | 按使用场景归类能力，列出使用方、模块或类、依赖、已有测试、缺口和证据。省略来源时检查本仓库。 |
| `history <能力> [来源]` | 还原当时为什么做、从哪里调用、依赖什么、遇到过什么问题、如何处理及留下的限制。 |
| `compare <能力> [来源]` | 对照历史实现和当前框架，按接入成本、业务耦合、故障影响、兼容性和可测试性比较，建议保留、改造、暂缓或舍弃，并解释理由。 |
| `plan <能力>` | 先给出消费方最小用法，再划分框架和业务职责。列出默认行为、扩展点、失败处理、非目标、最小验收和学习问题。 |
| `roadmap` | 基于已盘点的能力和 OpenSpec 进度提出阶段顺序，说明前置依赖、选择依据、每阶段可演示的结果与暂缓项。 |
| `doc <主题>` | 将当前讨论中已核实的结论写入或合并到 `docs/` 下的主题文档。保留人工补充，标出候选方案、证据缺口和待决问题。 |

### 用操作日志做一次历史复盘

按需分次发送。前四步用于分析，最后一步才写入文档。

```text
history 操作日志 参考我附上的旧项目切面
compare 操作日志 重点看敏感字段、异常处理和持久化失败
plan 日志 Starter 先考虑不接数据库的应用
study Spring AOP 为什么同类内部调用可能绕过切面
doc 操作日志历史复盘与组件规划
```

一份有用的复盘应能解释下面几件事。

| 要回答的问题 | 本项目的例子 |
| --- | --- |
| 当前能确认什么 | [LogAspect](../stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-log/stronger-microservices-cloud-log-core/src/main/java/io/stronger/log/aspect/LogAspect.java) 已有请求和响应日志处理，`saveOperLog` 中的远程持久化仍为 TODO。 |
| 哪个决定还没做 | 如果消费方没有日志服务，是否仅记录文件？写入端超时是否影响业务返回？ |
| 如何验证 | 区分文件输出、敏感字段过滤、业务异常透传和远程写入四个场景，分别列证据。 |
| 下次怎样复用 | 写清最小依赖、开关、可替换接口及回退方法，说明哪些策略由消费方决定。 |

## 2. OpenSpec 协作

本项目使用 [stronger-java 工作流](history/openspec.md)。`plan` 只提出建议，`spec new` 才创建变更材料。下表是对话快捷指令，终端命令见协作指南。

| 指令 | 执行内容 |
| --- | --- |
| `spec init` | 检查 OpenSpec CLI、项目配置、模板和 Codex 集成。已有配置时校验并报告缺口，保留自定义规则。 |
| `spec list` | 列出主规格、在途变更、所处阶段、任务进度和阻塞项。 |
| `spec new <变更名>` | 查重后，以小写短横线命名变更，准备提案、按能力划分的规格、设计和适用附件。用 AC 编号关联场景，停在设计确认前。 |
| `spec review [变更名]` | 一次展示本版材料、影响的消费方、依赖与契约、风险、回退方案和待决问题。 |
| `spec update <变更名> <调整内容>` | 修订相关材料，说明差异和受影响的 AC。保留人工修订和历史基线，范围变化时重新确认。 |
| `spec apply [变更名]` | 核对确认依据和当前版本，按任务实施并验证。缺少有效确认时列出待审材料。 |
| `spec verify [变更名]` | 逐项核对 AC、代码差异和测试证据，在变更目录写入 `review.md` 或后续版本，记录问题和未验证项。 |
| `spec archive [变更名]` | 验收通过后核对任务、评审和主规格同步情况，归档并执行严格校验。未完成项保持开放。 |

**如何确认设计**　审阅完当前版本后，可明确回复“我确认刚才展示的 verify-redis-switch 规格与设计，请保存基线并生成任务，暂不编码。”此时才创建 `design-confirmation.md` 和 `tasks.md`。准备实施时另发 `spec apply verify-redis-switch`。

有多个候选变更时请指定名称。创建变更、请求评审、输入 `go` 或看到 CLI 显示 `ready` 都不能代替设计确认。

## 3. 工程开发与组件验证

新增或调整 Starter 时，按 [Starter 接入文档编写规范](Starter接入文档编写规范.md) 更新根 README 和组件接入指南，核对示例、依赖和链接。

先用 `mvn -v` 核对 JDK 25。在仓库根目录按实际 POM 选模块。当前框架提供公共库和 Starter，验证重点是消费应用能否正确接入。

| 指令 | 执行内容 |
| --- | --- |
| `check` | 核对 JDK、Maven、OpenSpec、聚合关系、Parent 与 BOM 版本、模块坐标和现有测试。 |
| `build [模块]` | 执行 `mvn clean package`，汇报构建结果、产物和失败原因。 |
| `test [模块]` | 执行 `mvn test`，按模块报告通过、失败、错误和跳过数量。 |
| `verify [模块]` | 执行 `mvn clean verify`，标明实际运行的检查和仍缺少的集成证据。 |
| `deps <模块>` | 检查依赖树、BOM 管理、重复版本及意外传递引入的依赖，给出具体路径。 |
| `smoke <组件>` | 用独立临时消费项目验证最小接入。分别覆盖继承 Parent 和导入 BOM，使用独立业务版本。按组件核对默认、禁用、业务覆盖和未引入时的行为。 |
| `it redis <端口>` | 针对指定的本机独立测试 Redis 执行 `mvn -Dstronger.redis.test.port=<端口> clean verify`。核对真实读写、前缀、锁释放与断连场景，报告跳过项。 |
| `debug <问题>` | 复现并定位问题，提供调用链、证据、影响和修复建议，默认不修改源码。 |
| `fix <问题>` | 在已明确的修复范围内补充回归用例、修复并验证。涉及在途变更时核对已确认范围。 |

**模块选择**　省略模块时构建整个工程。指定模块时追加 `-pl :<artifactId> -am`。例如 `test redis` 对应以下命令。

```sh
mvn -pl :stronger-microservices-cloud-redis-spring-boot-starter -am test
```

| 简称 | Maven artifactId |
| --- | --- |
| `common` | `stronger-microservices-cloud-common` |
| `domain` | `stronger-microservices-cloud-domain` |
| `log-core` | `stronger-microservices-cloud-log-core` |
| `log-auto` | `stronger-microservices-cloud-log-autoconfigure` |
| `log` | `stronger-microservices-cloud-log-spring-boot-starter` |
| `redis-core` | `stronger-microservices-cloud-redis-core` |
| `redis-auto` | `stronger-microservices-cloud-redis-autoconfigure` |
| `redis` | `stronger-microservices-cloud-redis-spring-boot-starter` |

执行 `smoke 日志` 时按 [Log Starter 接入指南](../stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-log/README.md) 验证两种接入、宿主配置、切面替换和敏感数据过滤。分别检查实际文件、控制台与 `OperationLogEvent`，保留远程持久化 TODO。

[Redis 集成测试](../stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-redis/README.md) 使用数据库 0 和 3，指令会读写测试键。只使用确认可用的独立测试实例。普通 `verify` 未指定测试端口时，部分用例会跳过。配置绑定成功与实际连接验证要分别报告。

## 4. 项目进度与技术复盘

依据 Git 差异、确认过的设计、OpenSpec 任务、实际测试和用户提供的记录汇总。将已验证的能力、待验收的实现、候选功能和学习问题分开。

| 指令 | 执行内容 |
| --- | --- |
| `today` | 汇总今天已完成、待确认、受阻和可继续的事项，附对应证据。 |
| `next` | 推荐下一项最小任务，说明先做它的理由、影响范围、验收方式和预期学习收获。 |
| `go` | 继续上一轮唯一明确且已授权的下一步。当前只做规划时继续规划，不自动开始编码。 |
| `progress` | 对照已确认计划汇总完成情况、偏差和风险。尚无计划时列出可核实的现状，不估算虚构的完成比例。 |
| `done` | 核对当前任务的验收证据，只更新已验证通过的对应勾选，保留待验收和未通过项。 |
| `summary` | 在对话中汇总本阶段结论、未决问题和下一步。 |
| `study <主题>` | 结合真实源码讲解机制、适用边界和常见误区，给出最小实验、预期结果和可观察信号。 |
| `quiz <主题>` | 围绕当前项目逐题提问，等回答后再点评、追问并给出参考答案和验证入口。 |
| `retro [YYYY-MM-DD]` | 按项目本地日期创建或更新 `docs/study/YYYY-MM-DD.md`，记录工作进展、技术复盘、可复现实验和自测题。保留已有手写内容。 |
| `weekly` | 在对话中汇总本周交付、纠正过的判断、未验证假设、复习题和下周实验。 |
| `handoff` | 在对话中生成可供新会话使用的交接摘要，包含目标、分支、关键决定、证据、限制和下一步。 |

### 用分布式锁做一次技术复盘

`study Redisson 看门狗续期` 可以从 [RedissonLockAspect](../stronger-microservices-cloud-starters/stronger-microservices-cloud-starter-redis/stronger-microservices-cloud-redis-core/src/main/java/io/stronger/redis/aspect/RedissonLockAspect.java) 开始。先找出看门狗和固定租约各自调用的 `tryLock` 重载，再设计两个并发调用竞争同一键的实验。保持业务耗时相同，只切换租约模式，观察第二个调用能否在第一个结束前进入。

`retro` 记录最初判断、实验条件、观测结果、原因和以后选型时要问的问题。尚未运行的实验标为待验证。仅完成设计时，记录备选方案、放弃理由和需要补充的证据。

## 5. Git 操作

操作前核对当前分支、上游、工作区、暂存区和实际目标。当前开发分支为 `0.0.1-SNAPSHOT`，执行时以仓库实际状态为准。分支或目标不明确时先说明情况，保留已有修改。

| 指令 | 执行内容 |
| --- | --- |
| `status` | 显示当前分支、上游、已知的领先或落后情况、暂存和未暂存改动、未跟踪文件。 |
| `diff` | 汇总工作区和暂存区差异，说明涉及模块及影响。 |
| `review` | 审查未提交改动，按严重程度列出问题、位置、复现依据和测试缺口。 |
| `commit [说明]` | 仅提交本次明确范围内的有效改动到本地。提供说明时沿用，省略时根据差异拟定中文 Conventional Commits 标题。 |
| `commot [说明]` | `commit` 的容错别名。 |
| `push` | 核对待推送提交和当前开发分支的上游，仅推送已有提交，保留未提交修改。 |
| `cp [说明]` | 先执行 `commit`，成功后执行 `push`。若无新改动，仅处理已确认范围内的待推送提交。 |
| `pull` | 从跟踪分支快进更新。出现分叉、冲突或可能覆盖本地修改时保留现场并报告。 |

例如 `commit docs: 补充日志组件复盘` 只创建本地提交。提交失败时停止后续推送，推送失败时保留本地提交。成功后报告分支、提交号和同步状态。

## 6. 执行边界

- 按当前请求限定的范围执行。只规划、暂不编码、暂不写文件等要求持续有效，直到用户明确调整。
- 直接发出对应 Git 指令或明确提出自然语言要求时，才执行相应操作。`go`、`done`、`retro` 和 `spec archive` 均不附带提交、推送、合并或发布。
- 排除凭据、真实业务数据、本机私有配置、IDE 文件和构建产物。发现无关的已暂存修改时不将其混入本次提交。
- 当前未约定统一的 Docker Compose 环境、IDEA 服务启动组或 Wiki 发布目标。涉及外部环境时先核实目标和授权，不沿用历史项目的实例、端口或发布地址。
- 新会话可先发送“请读取 `docs/Stronger-Agent操作快捷指令.md`，本次只做历史功能盘点和规划。”
