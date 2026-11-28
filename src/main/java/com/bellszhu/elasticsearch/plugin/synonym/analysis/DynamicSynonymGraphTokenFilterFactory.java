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
package com.bellszhu.elasticsearch.plugin.synonym.analysis;

import java.io.IOException;
import java.util.function.Supplier;

import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.synonym.SynonymMap;
import org.opensearch.common.settings.Settings;
import org.opensearch.env.Environment;

public class DynamicSynonymGraphTokenFilterFactory extends DynamicSynonymTokenFilterFactory {
    public DynamicSynonymGraphTokenFilterFactory(Environment env, String name, Settings settings) throws IOException {
        super(env, name, settings);
    }

    @Override
    protected TokenStream newFilter(TokenStream input, Supplier<SynonymMap> snapshots, boolean ignoreCase) {
        return new DynamicSynonymGraphFilter(input, snapshots, ignoreCase);
    }
}
