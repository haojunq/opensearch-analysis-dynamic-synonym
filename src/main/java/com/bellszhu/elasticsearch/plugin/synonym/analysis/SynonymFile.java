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
import org.apache.lucene.analysis.synonym.SynonymMap;

public interface SynonymFile extends AutoCloseable {
    SynonymMap reloadSynonymMap() throws IOException;

    boolean isNeedReloadSynonymMap() throws IOException;

    @Override
    default void close() throws IOException {
    }
}
