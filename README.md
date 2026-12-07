# Dynamic Synonym for OpenSearch

This is a fork of [bells/elasticsearch-analysis-dynamic-synonym](https://github.com/bells/elasticsearch-analysis-dynamic-synonym),
adapted to OpenSearch. It adds `dynamic_synonym` and `dynamic_synonym_graph` token
filters that reload a synonym dictionary from a local file or an HTTP(S) URL at a
configurable interval (default 60s).

The plugin keeps the original Apache-2.0 license, author attribution and version
declarations. See [NOTICE](NOTICE) and the [version notes](docs/OPENSEARCH_SUPPORT.md).

## Version

`main` targets the **OpenSearch 3.x GA line (3.0.0–3.10.1)** with **Java 21**.
All released 3.x versions are supported; CI builds and smoke-tests every version.
This is a classic plugin, so the ZIP must match the host OpenSearch version exactly:
build with `mvn -Drevision=<version> clean verify` and install that version's ZIP.

| Branch | OpenSearch | Java | Scope |
| --- | --- | --- | --- |
| `main` | 3.0.0, 3.1.0, 3.2.0, 3.3.0, 3.3.1, 3.3.2, 3.4.0, 3.5.0, 3.6.0, 3.7.0, 3.8.0, 3.9.0, 3.10.0, 3.10.1 | 21 | All 3.x GA versions |
| `2.x` | 2.19.8 | 17 | Latest 2.x only |
| `1.x` | 1.3.20 | 11 | Latest 1.x only |


## Host compatibility and release

This branch declares `dependencies={"opensearch":"^3.4.0"}` in the plugin
descriptor: one ZIP installs on any supported OpenSearch 3.x host. `release.yml`
builds this branch on `v3.10.1` tags or by manual dispatch, and uploads the ZIP
to a GitHub Release, including legacy exact ZIPs for 3.0.0-3.3.2. `1.x` keeps an exact version because that host does not
support the `dependencies` key.

## Do you need this plugin?

OpenSearch ships native `synonym` and `synonym_graph` filters and can rebuild
search analyzers (the internal `MapperService.reloadSearchAnalyzers` path).
However, the plugin still adds value when you need **automatic polling of an
external HTTP(S) dictionary** or **automatic local-file polling** without calling
a reload API yourself. See the [OpenSearch support notes](docs/OPENSEARCH_SUPPORT.md).

## Installation

1. Use JDK 21 and Maven 3.9.x, then run `mvn clean verify`.
2. Install the ZIP with
   `bin/opensearch-plugin install file:///absolute/path/to/opensearch-analysis-dynamic-synonym-3.10.1.zip`,
   then restart the node. The installed directory is `plugins/analysis-dynamic-synonym`.

## Example

```json
{
    "index" : {
        "analysis" : {
            "analyzer" : {
                "synonym" : {
                    "tokenizer" : "whitespace",
                    "filter" : ["remote_synonym"]
                }
            },
            "filter" : {
                "remote_synonym" : {
                    "type" : "dynamic_synonym",
                    "synonyms_path" : "http://host:port/synonym.txt",
                    "interval": 30
                },
                "local_synonym" : {
                    "type" : "dynamic_synonym",
                    "synonyms_path" : "synonym.txt"
                },
                "synonym_graph" : {
                    "type" : "dynamic_synonym_graph",
                    "synonyms_path" : "http://host:port/synonym.txt"
                }
            }
        }
    }
}
```

### Configuration

`type`: `dynamic_synonym` or `dynamic_synonym_graph`, *mandatory*

`synonyms_path`: A path relative to the OpenSearch config directory or an HTTP(S) URL, *mandatory*. OpenSearch grants all code read access to its config directory; paths outside it need a separate permission design.

`interval`: Positive delay in seconds between completed polling rounds, default: `60`, *optional*

`ignore_case`: Ignore case when matching input tokens, default: `false`, *optional*

`expand`: Expand, default: `true`, *optional*

`lenient`: Skip invalid Solr lines or WordNet synset groups, default: `false`, *optional*. Source read failures still fail the load.

`format`: Synonym file format, default: `''`, *optional*. Use `'wordnet'` for WordNet structure.

`updateable`: Restrict the filter to search-time analysis when `true`, default: `false`, *optional*. This does not enable or disable polling; both modes reload on the configured interval.

For multi-token synonyms, prefer `dynamic_synonym_graph` in a search analyzer.
Reloading synonyms does not change tokens already stored in an index.

## Update mechanism

* Local files: check modification time, size and file identity. Relative paths resolve under the OpenSearch config directory. Publish changes with a new modification time or atomic file replacement.
* Remote files: initially GET the dictionary, then check with conditional HEAD. 304 skips reloading; HEAD 405/501 falls back to GET; other errors keep the previous dictionary.
* A version is committed only after the complete dictionary parses successfully. Failed downloads, missing files and invalid rules preserve the previous map and are retried. Initial load failures reject analyzer creation.
* Empty dictionaries are valid. A token stream pins the latest snapshot at `reset()`; in-flight analysis keeps its original version.
* Each analysis chain owns its parser and source. Activation (polling and plugin registration) starts on first token-stream use, since OpenSearch does not expose an analyzer-validation context to chain-aware factories. Index removal or plugin shutdown releases polling tasks, HTTP clients and parsing analyzers.

Use UTF-8 dictionaries (remote responses may declare another charset). Reloading
is asynchronous across nodes and does not invalidate caches; clear them after
updates when required.

## Development documentation

* [Agent collaboration guide](AGENTS.md) — repository rules (中文).
* [Architecture](docs/ARCHITECTURE.md) — components, configuration and reload behavior (中文).
* [Development and verification](docs/DEVELOPMENT.md) — build commands and checks (中文).
* [OpenSearch support notes](docs/OPENSEARCH_SUPPORT.md) (中文).
* [Project review](docs/PROJECT_REVIEW.md) — dated findings and verification evidence (中文).

Run `mvn -Drevision=<version> clean verify` and
`python3 scripts/verify-package.py --version <version>` before delivery.
GitHub Actions runs these checks for every 3.x GA version and installs each
verified ZIP into the matching OpenSearch container for a smoke test. Older
lines are maintained on the `2.x` and `1.x` branches with a single pinned
host version each.

## License

Apache License 2.0. This fork retains the original author attribution and license
headers; modifications are licensed under Apache-2.0 as well.
