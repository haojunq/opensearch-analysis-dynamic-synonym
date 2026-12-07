# 开发与验证

先阅读根 [AGENTS.md](../AGENTS.md)。`main` 覆盖 OpenSearch 3.x GA 全线（3.0.0–3.10.1）/ Java 21，单模块 Maven 构建，无 Maven Wrapper；旧线在 `2.x`（2.19.8 / Java 17）与 `1.x`（1.3.20 / Java 11）分支。版本定位见 [OpenSearch 支持说明](OPENSEARCH_SUPPORT.md)。

## 环境和构建

推荐 JDK 21、Maven 3.9.x、Python 3（交付检查脚本），Docker 用于容器验收。先确认 Maven 实际使用的 JVM：

```sh
java -version
mvn -version
```

在仓库根构建某个 3.x 版本（默认 `revision` 为最新的 3.10.1）：

```sh
mvn -Drevision=3.10.1 clean verify
python3 scripts/verify-package.py --version 3.10.1
```

逐个验证全部 3.x GA 版本时，对 `3.0.0 3.1.0 3.2.0 3.3.0 3.3.1 3.3.2 3.4.0 3.5.0 3.6.0 3.7.0 3.8.0 3.9.0 3.10.0 3.10.1` 重复上述两条命令。CI 已用 matrix 覆盖这一清单。`2.x` / `1.x` 分支分别用对应的 Java 17 / 11 工具链，并只构建各自钉住的版本。

无 Maven Wrapper。Central 下载失败需检查 Maven 仓库/代理配置；`-DskipTests package` 只可排查打包，不是功能验证。

## 测试分层

| 测试 | 主要覆盖 |
| --- | --- |
| `SnapshotFilterTest` | 普通/Graph 空词库切换、稳定快照、多词位置与偏移、reset 复用、并发发布/分析 |
| `LocalSynonymFileTest` | 相对/绝对路径、时间回退、删除恢复、失败重试、空文件、WordNet、expand/lenient |
| `RemoteSynonymFileTest` | 临时 HTTP 服务；304、校验头提交、缺失头、405/501、GET 失败/解析失败恢复、超时、关闭取消请求 |
| `DynamicSynonymFactoryTest` | 首次使用前不激活、自动轮询、按分析链隔离 parser、两类 filter 链式使用、大小写、配置校验、初始化/关闭清理 |
| `scripts/smoke-test.py` | 在目标版本的隔离容器安装 ZIP 后，实际 `_analyze` 验证本地词库与受控 HTTP 词库的更新、失败保留和恢复，并检查 HTTP 索引删除后停止轮询 |

测试使用 JUnit 断言，自动创建/清理临时文件和服务；HTTP 服务使用临时端口。沙箱限制监听时应在允许监听的环境重跑，不禁用测试制造成功记录。

## ZIP 与安装验收

```sh
python3 scripts/verify-package.py --version 3.10.1
unzip -l target/releases/opensearch-analysis-dynamic-synonym-3.10.1.zip
unzip -p target/releases/opensearch-analysis-dynamic-synonym-3.10.1.zip plugin-descriptor.properties
```

脚本检查描述符生效属性（`opensearch.version`）、精确版本、必需文件（含 `plugin-security.policy`）、禁止打包的宿主/测试依赖、无 BOM 的 Java 21 字节码以及 Docker 版本对齐。

完整安装验证在隔离节点进行：

```sh
OS_VERSION=3.10.1 OS_URL=http://127.0.0.1:19200 \
  SYNONYM_FILE=/absolute/test-config/synonym-smoke.txt \
  SYNONYM_HTTP_HOST=127.0.0.1 python3 scripts/smoke-test.py
```

脚本要求 `SYNONYM_FILE` 是专用可写测试文件并映射到节点 `config/synonym-smoke.txt`。不要指向生产词库或生产集群。

WSL 2 下官方 tar 发行包可能因为 JVM cgroup 检测被 SecurityManager 拒绝而无法启动；本地验证可在 `OPENSEARCH_JAVA_OPTS` 中增加 `-XX:-UseContainerSupport` 绕过。这是宿主环境问题，与插件无关，容器/CI 不需要该参数。安装插件时需要 `opensearch-plugin install --batch` 自动确认 `SocketPermission`。

## Docker 与 CI

```sh
make build_image
make build_image_from_zip
make -n push_image image_host=example/ image_tag=v3.10.1
```

镜像基于 `opensearchproject/opensearch:${OS_VERSION}`，插件安装目录为 `/usr/share/opensearch/plugins/analysis-dynamic-synonym/`。CI 的 `verify.yml` 在 Temurin 21 上对全部 3.x GA 版本执行 Maven 与 ZIP 检查，并在对应版本的隔离容器中安装 ZIP 运行 smoke；`release.yml` 仅在已支持的 `v<version>` 标签且验证通过后发布镜像与 Release ZIP。`2.x` / `1.x` 分支的 CI 分别只构建 `2.19.8` / `1.3.20`。`make push_image` 与 `make build_image_and_push` 会发布明确标签，不作为本地验证命令。

## CodeGraph

如仓库存在 `.codegraph/`，先 `codegraph status`，源码变更后 `codegraph sync`。静态图不覆盖插件注册、配置字符串、权限策略与运行时分派；修改工厂/词库/filter 时仍执行 Maven 测试。

## 验证报告

记录命令、JDK/Maven/OS、通过/失败/跳过数、ZIP 与容器结果；环境阻塞单独说明，不用旧记录或源码审查代替新变更的运行证明。

## Release

推送 `v1.3.20`、`v2.19.8` 或 `v3.10.1` tag，或在 Actions 手动运行 `release.yml`（可选择 major）。工作流检出对应分支、使用对应 JDK（11/17/21）构建、运行 `verify-package.py`，并把 ZIP 上传到同名 GitHub Release。
