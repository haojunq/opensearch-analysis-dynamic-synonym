/*
 * SPDX-License-Identifier: Apache-2.0
 *
 * The OpenSearch Contributors require contributions made to
 * this file be licensed under the Apache-2.0 license or a
 * compatible open source license.
 *
 * Modifications Copyright OpenSearch Contributors. See
 * GitHub history for details.
 */
package com.bellszhu.elasticsearch.plugin;

import static org.opensearch.plugins.AnalysisPlugin.requiresAnalysisSettings;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.opensearch.index.Index;
import org.opensearch.index.IndexModule;
import org.opensearch.index.IndexSettings;
import org.opensearch.index.shard.IndexEventListener;
import org.opensearch.indices.cluster.IndicesClusterStateService.AllocatedIndices.IndexRemovalReason;
import org.opensearch.indices.analysis.AnalysisModule.AnalysisProvider;
import org.opensearch.index.analysis.TokenFilterFactory;
import org.opensearch.plugins.AnalysisPlugin;
import org.opensearch.plugins.Plugin;

import com.bellszhu.elasticsearch.plugin.synonym.analysis.DynamicSynonymGraphTokenFilterFactory;
import com.bellszhu.elasticsearch.plugin.synonym.analysis.DynamicSynonymTokenFilterFactory;

/** @author bellszhu */
public class DynamicSynonymPlugin extends Plugin implements AnalysisPlugin {
    private final Map<Index, List<DynamicSynonymTokenFilterFactory>> factories = new HashMap<>();
    private boolean closed;

    @Override
    public Map<String, AnalysisProvider<TokenFilterFactory>> getTokenFilters() {
        return Map.of(
            "dynamic_synonym", requiresAnalysisSettings((indexSettings, env, name, settings) ->
                prepare(indexSettings.getIndex(), new DynamicSynonymTokenFilterFactory(env, name, settings))),
            "dynamic_synonym_graph", requiresAnalysisSettings((indexSettings, env, name, settings) ->
                prepare(indexSettings.getIndex(), new DynamicSynonymGraphTokenFilterFactory(env, name, settings)))
        );
    }

    private <T extends DynamicSynonymTokenFilterFactory> T prepare(Index index, T factory) {
        factory.setActivationListener(() -> register(index, factory));
        return factory;
    }

    private synchronized DynamicSynonymTokenFilterFactory register(Index index, DynamicSynonymTokenFilterFactory factory) {
        if (closed) {
            factory.close();
            throw new IllegalStateException("Dynamic synonym plugin is closed");
        }
        factory.setCloseListener(() -> unregister(index, factory));
        factories.computeIfAbsent(index, ignored -> new ArrayList<>()).add(factory);
        return factory;
    }

    private synchronized void unregister(Index index, DynamicSynonymTokenFilterFactory factory) {
        List<DynamicSynonymTokenFilterFactory> registered = factories.get(index);
        if (registered != null) {
            registered.remove(factory);
            if (registered.isEmpty()) {
                factories.remove(index);
            }
        }
    }

    @Override
    public void onIndexModule(IndexModule module) {
        module.addIndexEventListener(new IndexEventListener() {
            @Override
            public void afterIndexRemoved(Index index, IndexSettings settings, IndexRemovalReason reason) {
                closeIndex(index);
            }
        });
    }

    void closeIndex(Index index) {
        List<DynamicSynonymTokenFilterFactory> removed;
        synchronized (this) {
            removed = factories.remove(index);
        }
        if (removed != null) {
            removed.forEach(DynamicSynonymTokenFilterFactory::close);
        }
    }

    @Override
    public void close() throws IOException {
        List<DynamicSynonymTokenFilterFactory> remaining;
        synchronized (this) {
            closed = true;
            remaining = factories.values().stream().flatMap(List::stream).collect(Collectors.toList());
            factories.clear();
        }
        remaining.forEach(DynamicSynonymTokenFilterFactory::close);
        super.close();
    }
}
