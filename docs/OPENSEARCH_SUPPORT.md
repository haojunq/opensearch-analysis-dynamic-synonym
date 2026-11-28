# OpenSearch 原生能力与插件定位

更新日期：2026-11-26。依据为本地 OpenSearch 3.9.0 源码（`2dd7372`）、Lucene 10.5.1 与 Maven API。

## 结论

OpenSearch 自带 `synonym` / `synonym_graph` token filter，并在 `MapperService.reloadSearchAnalyzers`
中提供重建搜索分析器的内部路径。本插件的价值集中在两点：

1. 直接轮询外部 HTTP(S) 词库服务，无需调用重载 API；
2. 自动轮询本地配置文件，无需人工触发。

`updateable` 的拼写沿用上游契约。它限制 filter 只能用于搜索分析器，**不是**定时刷新开关；两种模式下插件都会轮询。索引时同义词变化只影响后续写入，已有文档需重建索引。

## 版本

| 插件版本 | OpenSearch | Java | 状态 |
| --- | --- | --- | --- |
| 当前源码 | 3.9.0 | 21 | 唯一明确支持的构建目标 |

经典插件 ZIP 必须与宿主版本精确匹配。插件描述符使用 `opensearch.version`，不使用 Elasticsearch 的 `elasticsearch.version`。

## 与上游 Elasticsearch 版本的主要差异

| 项目 | 上游 ES 9.5.4 | 本 fork（OpenSearch 3.9.0） |
| --- | --- | --- |
| 宿主 API 包 | `org.elasticsearch.*` | `org.opensearch.*` |
| 链感知工厂 | 带 `IndexCreationContext` 参数 | 4 参重载；无校验上下文 |
| 校验期行为 | `METADATA_VERIFICATION` 时只解析不激活 | 首次 `create()` 才激活轮询与登记 |
| 安全模型 | `entitlement-policy.yaml` | `plugin-security.policy`（`SocketPermission`） |
| 描述符键 | `elasticsearch.version` | `opensearch.version` |
| 宿主依赖作用域 | compile（上游 POM 将宿主库标为 provided） | `provided`（OpenSearch POM 将 Lucene/Log4j 标为 compile，必须显式排除） |
| Lucene | 10.x | 10.5.1，`SynonymFilter`/`SynonymGraphFilter` 与 3 参 Solr/WordNet parser 均可用 |

## 资源与权限

OpenSearch 的动态安全策略已向所有代码授予 `config/` 目录 `read,readlink`，因此本地词库读取无需额外策略。远程词库需要 ZIP 根目录的 `plugin-security.policy` 授予 `java.net.SocketPermission "*", "connect"`。不扩大到其他文件路径或权限。
