# 项目审查与修复记录

## 版本范围描述符与统一 Release（2026-12-07）

- `3.x` / `2.x` 分支的 `plugin-descriptor.properties` 改用 `dependencies`（分别为 `^3.4.0` / `^2.13.0`），同一 ZIP 可安装在对应 major 的多个宿主版本上；`1.x` 宿主不支持该键，保留精确 `opensearch.version=1.3.20`。
- 2.x 范围从 2.13.0 起：宿主从 2.13.0 才支持 `dependencies`，且插件使用的 core `Index` API 从 2.10.0 才提供。
- 新增 `.github/workflows/release.yml`：tag `v<version>`（1.3.20 / 2.19.8 / 3.10.1）或手动按 major 触发，按分支构建并把 ZIP 发布到 GitHub Release；旧的 `build-and-publish-docker-image.yml` 已删除，避免重复发布镜像。
- `verify-package.py` 按分支校验 major 前缀、描述符范围/精确键、Java 目标与字节码，不再限定单个补丁版本。
- 本地已创建 tag `v1.3.20`、`v2.19.8`、`v3.10.1`，未 push；远程构建与安装验证结果待补充。


## 多版本维护矩阵（2026-12-05）

| 分支 | 宿主版本 | Java | 策略 |
| --- | --- | --- | --- |
| `main` | 3.0.0–3.10.1 全部 GA（14 个版本） | 21 | 一套源码，按 `-Drevision` 逐版本构建；CI matrix 覆盖全部版本 |
| `2.x` | 2.19.8 | 17 | 只维护最新补丁版 |
| `1.x` | 1.3.20 | 11 | 只维护最新补丁版 |

适配依据：3.x 全线的 `org.opensearch.core.index.Index`、`Environment.configDir()`、4 参 `getChainAwareTokenFilterFactory`、`getSynonymFilter()`、`getAnalysisMode()` 均可用；`2.x` 分支保留 `org.opensearch.core.index.Index`（2.19.8 已提供 core 模块），只把 `configDir()` 改回 `configFile()`，使用 Java 17；`1.x` 需改回 `org.opensearch.index.Index`，并替换 Java 16 的 `Stream.toList()` 与 Java 15 的 `StringBuilder.isEmpty()`，使用 Java 11。

验证状态（2026-12-05，远程 192.168.0.126，Maven 3.9.6 + JDK 21/17/11）：
- `main`：3.0.0–3.10.1 全部 14 个 GA 版本逐版本 `mvn -Drevision=<version> clean verify` 成功；每个版本 27 tests / 0 failures / 0 errors / 0 skipped；`verify-package.py --version <version>` 全部通过（9 个 ZIP 条目、精确版本、Java 21 字节码、16 个 class）。
- `2.x`：2.19.8 / JDK 17，27 tests 全通过，ZIP 检查通过（Java 17 字节码）。
- `1.x`：1.3.20 / JDK 11，27 tests 全通过，ZIP 检查通过（Java 11 字节码）。
- 隔离节点 smoke（安装 ZIP 后 `_analyze`）：3.0.0、3.9.0、3.10.1、2.19.8、1.3.20 均 4 项 PASS——本地词库空→更新→非法规则保留→清空→恢复；HTTP 词库刷新、失败保留、恢复、索引删除后停止轮询。
- 说明：Maven Central 最新可构建旧线为 2.19.8 / 1.3.20，本地源码的 2.19.9 / 1.3.21 未发布；未 push、未打 tag、未发布镜像；集群长时间负载未验证。

## OpenSearch 3.9.0 移植（2026-11-26）

本仓库从 `bells/elasticsearch-analysis-dynamic-synonym` fork，目标宿主为 OpenSearch 3.9.0 / Java 21。保留上游 Apache-2.0 许可、作者归属与版本声明；修改部分同样采用 Apache-2.0。

已按 OpenSearch 3.9.0 源码核对并完成：

| 上游 ES 行为 | OpenSearch 适配 |
| --- | --- |
| `org.elasticsearch.*` API | 全量替换为 `org.opensearch.*` |
| 链感知工厂带 `IndexCreationContext` | 改为 OpenSearch 4 参重载；OpenSearch 的 5 参重载默认委托到 4 参，且其 `analyzersBuiltSoFar` 在 `AnalysisRegistry` 中传入 `null`，故不覆盖 |
| `METADATA_VERIFICATION` 时只解析、不激活 | 该上下文未暴露给工厂；改为首次 `create()` 才登记并启动轮询，构建分析器（含模板校验）不激活 |
| `IndexRemovalReason` 顶层类 | 改用 `IndicesClusterStateService.AllocatedIndices.IndexRemovalReason` |
| `entitlement-policy.yaml` | 改为 `plugin-security.policy`，仅授予 `java.net.SocketPermission "*","connect"`；config 目录读权限由 OpenSearch 动态策略提供 |
| 描述符 `elasticsearch.version` | 改为 `opensearch.version=3.9.0` |
| 宿主依赖传递作用域 | OpenSearch 3.9.0 的 POM 将 Lucene/Log4j 等声明为 compile；宿主依赖改为 `provided`，避免 ZIP 打包重复宿主类导致 jar hell |
| ZIP / Docker / CI | 产物名、镜像 `opensearchproject/opensearch:3.9.0`、安装目录 `/usr/share/opensearch/plugins/analysis-dynamic-synonym/` 全部对齐 |

Lucene 10.5.1 中 `SynonymFilter`、`SynonymGraphFilter` 及 3 参 `SolrSynonymParser` / `WordnetSynonymParser` 仍存在（OpenSearch 自身源码在用），词库解析与 delegate 算法未改动。

### 验证状态

- 已完成：基于本地 OpenSearch 3.9.0 源码的 API 逐项核对；Java 源码、POM、描述符、策略、脚本、Dockerfile、CI 与文档的版本对齐。
- 已运行：`mvn --batch-mode --no-transfer-progress clean verify`（Microsoft JDK 21.0.13.1 / Maven 3.9.9，Windows）→ **27 tests, 0 failures, 0 errors, 0 skipped**；`python scripts/verify-package.py` → 9 个 ZIP 根条目，版本 `3.9.0`、Java 21 字节码、描述符键与 `plugin-security.policy` 均通过。ZIP 仅含项目 JAR、`httpclient5`/`httpcore5`/`slf4j-api`、描述符、策略、LICENSE 与 NOTICE。
- 已运行：WSL Ubuntu 中官方 OpenSearch 3.9.0 tar 发行包单节点（`3.9.0`，Lucene 10.5.1），`opensearch-plugin install --batch` 安装成功（仅提示 `SocketPermission` 额外权限），节点日志确认 `loaded plugin [analysis-dynamic-synonym]`。`scripts/smoke-test.py` 四项全部 PASS：
  - `dynamic_synonym` / `dynamic_synonym_graph` 本地词库：空→更新→非法规则保留→清空→恢复；
  - 两种 filter 的 HTTP 词库：刷新、失败保留、恢复、索引删除后停止轮询。
- 环境说明：WSL 2 下 OpenSearch 3.9 默认 JVM cgroup 检测会因 SecurityManager 拒绝 `/sys/fs/cgroup/non-systemd/memory.max` 而启动失败；本地验证通过 `OPENSEARCH_JAVA_OPTS` 增加 `-XX:-UseContainerSupport` 绕过，与插件无关。容器/CI 环境无需此参数。
- 不作断言：未验证其他 OpenSearch 版本、集群级长时间负载或远端 GitHub Actions 运行结果；本机无 Docker daemon，未实跑容器镜像构建。

上游历史审查证据保留在原仓库，不代表本 fork 当前源码的构建版本。

## 3.x 宿主范围缺陷处理（2026-12-07）

- OpenSearch 3.0.0-3.3.x 解析 `4.0.0` 会走 legacy 版本编码，`^3.4.0` 被误判不兼容；实际安装验证 3.9.0 通过、3.0.0 失败。
- 3.x 主 ZIP 声明 `^3.4.0`；release 工作流另为 3.0.0-3.3.2 构建精确版 ZIP，均发布到同一 GitHub Release。

## 最终发布验证（2026-12-07）

- 三个分支的 `release.yml` 均通过 YAML 解析；`verify-package.py` 全部通过语法检查。
- 远程（192.168.0.126）构建：`1.x` 1.3.20 / JDK 11、`2.x` 2.19.8 / JDK 17、`3.x` 3.10.1 范围 ZIP 与 3.0.0 精确 ZIP / JDK 21，均 `mvn clean verify` 成功并通过 ZIP 检查。
- 隔离节点 smoke：范围 ZIP（3.10.1 构建）安装在 OpenSearch 3.9.0 上 4 项 PASS；精确 ZIP（3.0.0）安装在 3.0.0 上 4 项 PASS；2.19.8 / 1.3.20 继续 4 项 PASS。
- 已创建本地 tag `v1.3.20`、`v2.19.8`、`v3.10.1`（未 push）。


## Verify CI 对齐（2026-12-07）

- `verify.yml` 对 3.0.0-3.3.2 使用 `plugin-descriptor-exact.properties` 构建并以 `--exact` 校验；3.4.0 及以上继续使用 `dependencies` 范围。
- 修复 GitHub 上 `843d2e2` 的 Verify 失败（旧矩阵未切换描述符模式）。

## Release 工作流修正（2026-12-07）

- 原 `release.yml` 在 job 级 `if` 使用 `matrix` 上下文，GitHub 直接拒绝运行（无 job 生成）。
- 改为 `build_1x` / `build_2x` / `build_3x` 三个独立 job，按 tag 或手动输入选择；不再使用 matrix。

## Release 暂存目录修正（2026-12-07）

- 3.x 的 legacy 循环中 `mvn clean` 会删除 `target/`，导致 `target/publish` 消失、`cp` 失败；改为暂存到 `$RUNNER_TEMP/publish`，artifact 与 Release 上传均从该目录读取。
