# 架构与行为

当前源码（`1.x` 分支）针对 OpenSearch 1.3.20，Java 11，产生精确匹配宿主版本的经典插件 ZIP；`main` 覆盖 3.x GA 全线（3.0.0–3.10.1 / Java 21），`2.x` 分支只维护 2.19.8 / Java 17。版本定位见 [OpenSearch 支持说明](OPENSEARCH_SUPPORT.md)，测试命令见 [开发指南](DEVELOPMENT.md)。

## 组件边界

| 组件 | 职责 |
| --- | --- |
| `DynamicSynonymPlugin` | 注册两种 filter，按 OpenSearch Index 跟踪工厂，索引移除/插件关闭时释放资源 |
| `DynamicSynonymTokenFilterFactory` | 读取配置，按分析链创建独立解析 Analyzer、词库源和快照；首次使用时启动轮询 |
| `DynamicSynonymGraphTokenFilterFactory` | 复用基础工厂，只改变 TokenStream 类型 |
| `SynonymFile` / 两个实现 | 检查源版本，读取完整词库，成功解析后提交版本标记 |
| `SynonymRuleParser` | 复用 Lucene 的 Solr/WordNet parser；宽容模式按行或 synset 组跳过不可解析规则 |
| `AbsSynonymFilter` | 在 `reset()` 时取快照，管理一次分析周期的 delegate 生命周期 |
| `DynamicSynonymFilter` / `DynamicSynonymGraphFilter` | 委托宿主 Lucene 的 `SynonymFilter` / `SynonymGraphFilter` 算法 |

```mermaid
flowchart TD
    P[插件 / Index 生命周期] --> F[工厂]
    F --> C[每条分析链独立 ChainState]
    C --> A[专用解析 Analyzer]
    C --> S[本地或远程 SynonymFile]
    U[首次 create/reset] --> F
    F --> W[单线程 fixed-delay 轮询]
    W --> S
    S --> B[完整读取 / 解析新 SynonymMap]
    B --> V[volatile 发布完整快照]
    V --> R[TokenStream reset 获取版本]
    R --> L[Lucene delegate 完成当前分析]
```

## 热更新一致性

链感知工厂构建时只读取/解析一次词库并建立 `ChainState`，不登记到插件、不启动定时任务。OpenSearch 的 `TokenFilterFactory` 没有 ES 的 `IndexCreationContext` 参数，因此无法从宿主获得元数据校验信号；这里改为在特化工厂首次 `create()` 时激活：登记工厂并启动单线程 `scheduleWithFixedDelay` 轮询。仅构建分析器（包括模板校验）不会触发激活。索引移除回调释放已激活的工厂。

每个工厂只有一个 daemon executor。链内加载与关闭协调；读取或解析失败不替换现有 map。轮询错误日志只记录 filter 名和异常类型，避免打印规则或带凭据的 URL。

新 map 通过 `volatile` 发布，不枚举或改写活跃过滤器。过滤器在 `reset()` 读取当前 map，在同一次 TokenStream 周期的 `incrementToken()` / `end()` 中保持该版本。

空词库是成功加载的一种状态：delegate 直接使用输入流，但 wrapper 始终存在，因此空→非空→空都可更新。旧 delegate 与新 delegate 共享 input/attributes；更换时不能关闭旧 delegate，否则会提前关闭输入。

两个特化工厂统一返回 identity `getSynonymFilter()`，避免后续同义词规则带入堆叠输出。Graph 多词路径保留位置长度；用于索引时仍需考虑 `flatten_graph`，推荐用于搜索分析。

## 配置

| 配置 | 默认值 | 含义 |
| --- | --- | --- |
| `type` | 必填 | `dynamic_synonym` 或 `dynamic_synonym_graph` |
| `synonyms_path` | 必填，非空白 | HTTP(S) URL，或 OpenSearch config 目录下的相对路径 |
| `interval` | `60` | 正整数秒；每轮结束后等待的时间 |
| `ignore_case` | `false` | 匹配输入时忽略大小写 |
| `expand` | `true` | parser 的等价规则展开选项 |
| `lenient` | `false` | 宽容解析选项；不代表吞掉网络错误 |
| `format` | 空字符串 | `wordnet`（不区分大小写）使用 WordNet，其他值使用 Solr parser |
| `updateable` | `false` | true 返回 `SEARCH_TIME`，false 返回 `ALL`；两者都轮询 |

## 源版本与失败处理

本地路径使用 `env.configFile().resolve(location)`；UTF-8 读取，比较修改时间、长度及 file key。读取前后版本标记不一致时丢弃本次加载，下轮重试。只有解析成功后提交标记；删除/读取失败保留旧 map。

远程首次直接 GET。之后 HEAD 带上一次成功 GET 的 ETag/Last-Modified：304 不更新；200 且标记变化或两个头都缺失则 GET；405/501 回退本轮 GET；其他状态视为检查失败。GET 仅接受 200，按 Content-Type charset 解析，未声明则 UTF-8。空内容是有效空词库。HTTP 错误、断连、超时、非法规则都保留旧 map，失败后下轮继续 GET。

HTTP 显式设置 10 秒建连/连接池获取超时、HEAD 最长 15 秒响应超时、GET 60 秒响应超时；重试最多额外一次，忽略任意长的 Retry-After。

## 资源生命周期

工厂关闭时先停止调度、标记链关闭并关闭 source（远程 client close 中断在途 HTTP），再关闭解析 Analyzer。已关闭链不会发布新 map。关闭可重复调用；插件监听 `afterIndexRemoved`，清理删除、关闭或移除索引对应的工厂；插件退出作最终兜底。

## 安全与交付

ZIP 根目录包含 `plugin-descriptor.properties`（键 `opensearch.version`）、`plugin-security.policy`、`LICENSE`、`NOTICE`、项目 JAR 与 HTTP 依赖 JAR。`plugin-security.policy` 仅授予 `SocketPermission "*","connect"`。不打包宿主 OpenSearch/Lucene/Log4j 或测试 JAR。

POM 的 `revision` 默认 `1.3.20`，Java 使用 `--release 11`；本分支只构建这一个宿主版本。Java 11 兼容替换：`Stream.toList()` 改为 `Collectors.toList()`，`record` 改为带构造器和访问器的 final 类，`StringBuilder.isEmpty()` 改为 `length() > 0`。

## 宿主版本声明

ZIP 根目录的 `plugin-descriptor.properties` 在 2.x/3.x 使用 `dependencies` 范围声明宿主兼容性，1.x 使用精确 `opensearch.version`。发布由 `.github/workflows/release.yml` 负责，按 major 分支构建 ZIP。
