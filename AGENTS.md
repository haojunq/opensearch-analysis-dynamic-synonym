# 项目协作指南

本文件适用于整个仓库。面向用户的沟通默认使用中文；公开 README 保持英文，Java 标识符沿用现有风格。本仓库是 `bells/elasticsearch-analysis-dynamic-synonym` 的 OpenSearch fork；`main` 覆盖 OpenSearch 3.x GA（3.0.0–3.10.1）/ Java 21，`2.x` 与 `1.x` 分支分别只维护 2.19.9 / 1.3.21。

## 开始任务前

1. 阅读本文件、`README.md` 和与任务有关的文档：
   - `docs/OPENSEARCH_SUPPORT.md`：原生 OpenSearch 能力、插件价值和版本边界。
   - `docs/ARCHITECTURE.md`：组件职责、加载链路和运行时边界。
   - `docs/DEVELOPMENT.md`：环境、构建、测试和发布检查。
   - `docs/PROJECT_REVIEW.md`：有日期的审查快照、已知问题和验证缺口。
2. 检查 `git status --short`、相关源码及构建配置，保护已有修改。
3. 以当前代码、`pom.xml` 和本地对应版本的 OpenSearch 源码为事实依据；上游 ES 文档和注释可能过期。
4. 修改前简要说明设计考量。涉及热更新、兼容版本或失败语义时，先明确预期行为和验证方法。

## CodeGraph 导航

如仓库存在 `.codegraph/`，先 `codegraph status`，再用 `query`、`node` 和 `impact` 定位符号。索引过期或修改源码后 `codegraph sync`；无需重复 `init`。

CodeGraph 仅用于辅助导航。它不覆盖配置字符串、插件注册、安全策略和运行时分派；修改工厂/词库/filter 时仍执行 Maven 测试。保留索引忽略设置，不手改索引数据库。

## 项目定位与目录

单模块 Maven Java 项目，提供 OpenSearch 的 `dynamic_synonym` 和 `dynamic_synonym_graph` token filter。没有 Spring Boot、前端或其他模块。

| 路径 | 职责 |
| --- | --- |
| `pom.xml` | OpenSearch 依赖、按分支的 Java 编译目标（3.x=21 / 2.x=17 / 1.x=11）、测试及打包配置 |
| `src/main/java/com/bellszhu/elasticsearch/plugin/DynamicSynonymPlugin.java` | 插件注册、工厂跟踪和关闭（包名保留上游以维持出处） |
| `src/main/java/com/bellszhu/elasticsearch/plugin/synonym/analysis/` | 分析链工厂、词库读取、轮询和 Lucene token filter |
| `src/main/resources/` | 插件描述符与 `plugin-security.policy` |
| `src/main/assemblies/plugin.xml` | 可安装 ZIP 的布局和依赖选择 |
| `src/test/java/` | 词库、快照和工厂回归测试 |
| `scripts/` | ZIP 检查与隔离节点 smoke |
| `ti_synonym.txt` | 大型词库文件，未被当前测试或打包显式引用 |
| `Dockerfile`、`Makefile`、`.github/workflows/` | 容器构建及标签触发发布 |

## 实现约束

- 版本矩阵以分支为单位：`main` 支持 3.x 全部 GA（3.0.0–3.10.1，Java 21），`2.x` 只支持 2.19.9（Java 17），`1.x` 只支持 1.3.21（Java 11）。经典插件 ZIP 要求精确匹配宿主版本；升级时同步检查 POM、描述符模板、Docker 基础镜像、CI 矩阵及 README，不要编辑 `target/` 生成物。
- 保持插件入口、分析链工厂、词库 I/O 和 token 处理的职责分离。优先复用 Lucene parser 与 HttpClient 5，不自行重写通用解析器或 HTTP 客户端。
- 同义词解析必须使用当前分析链的 tokenizer、char filters 和前置 token filters；不能绕过 chain-aware 工厂直接调用外层 `create()`。
- 两类过滤器行为不同：普通过滤器修复不能自动代表 graph 过滤器已正确。
- 热更新必须先完整构建 map，再通过 volatile 发布；每个 TokenStream 只在 reset 时取快照。OpenSearch 不向链感知工厂暴露 `IndexCreationContext`，因此激活（登记与轮询）推迟到特化工厂首次 `create()`。不要恢复后台线程改写活跃 filter 的旧实现。
- 修改轮询或词库失败处理时，覆盖首次加载、成功更新、解析失败、空词库、删除/恢复、远程错误及重试语义。首次失败阻止初始化；刷新失败保留旧 map 并重试。空内容是有效版本，不得用空规则或占位规则掩盖读取错误。
- 明确 Analyzer、Reader、HTTP response/client、定时任务及 executor 的所有权和释放时机。新增 HTTP 请求需要合理超时、状态码处理和资源释放。
- `updateable=true` 表示仅允许搜索时使用，不是定时刷新开关。配置键拼写属于外部契约，不随意重命名。
- 两个 wrapper 委托 Lucene 原生过滤器，保留 Apache 授权头与归属。修改 token 处理要验证词项、位置增量、位置长度、偏移量及 reset 后复用。
- 避免输出完整远程词库、带凭据的 URL 或密钥；不要为了让测试通过而扩大 `plugin-security.policy` 权限。
- Java 源文件保留 Apache-2.0 SPDX 头与上游 `@author` 归属；修改文件保留 "Modifications Copyright OpenSearch Contributors"。

## 修改和验证

- 首选 JDK 21（3.x）/ 17（2.x）/ 11（1.x）和 Maven 3.9.x；无 Maven Wrapper，先执行 `java -version`、`mvn -version` 核实 Maven 使用的 JVM。
- Java 或依赖修改通常执行 `mvn test`；打包、版本和交付变更执行 `mvn -Drevision=<version> clean verify` 并检查 ZIP；`main` 需覆盖 3.x 全部 GA 版本，旧线分支只覆盖各自钉住的版本。
- JUnit 远程测试监听临时本地 HTTP 端口；隔离节点验证由 `scripts/smoke-test.py` 和 CI 中对应版本的容器承担。必须分别报告通过、失败和跳过数量。
- `-DskipTests` 只可作为编译/打包排查，不能作为功能验证通过依据。沙箱端口限制或依赖下载失败应记录为环境阻塞，不要改业务代码掩盖。
- 新增回归测试应自动准备和清理临时资源；HTTP 测试使用可控本地服务，避免固定外部地址或长时间睡眠。
- 纯文档变更检查链接、配置默认值、命令和 `git diff --check`。不为文档增加无意义测试。
- 不做无关格式化、批量词库改写或生成物入库；不要使用 `git add .`。未经明确要求不提交、推送、打标签或发布镜像。
- `make push_image` 与 `make build_image_and_push` 会发布明确标签，不作为本地验证命令。

## 文档维护

行为或配置变化同步 README；结构变化同步架构文档；验证方式变化同步开发文档。审查项修复后补充日期和真实证据。保持一份根 `AGENTS.md`。

本仓库没有 OpenSpec 或其他 SDD 工具配置。复杂功能可先写简短设计与验收条件，但不要宣称已有规范工作流，也不要仅为补文档引入框架或多套重复的 AI 指令文件。
