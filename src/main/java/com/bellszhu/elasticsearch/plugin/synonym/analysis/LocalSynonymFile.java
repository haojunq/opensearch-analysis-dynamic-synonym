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
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.Objects;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.synonym.SynonymMap;
import org.opensearch.env.Environment;

/** @author bellszhu */
public class LocalSynonymFile implements SynonymFile {
    private final Path path;
    private final Analyzer analyzer;
    private final String format;
    private final boolean expand;
    private final boolean lenient;
    private Stamp committed;
    private boolean retry = true;

    LocalSynonymFile(Environment env, Analyzer analyzer, boolean expand, boolean lenient,
                     String format, String location) {
        this.path = env.configFile().resolve(location);
        this.analyzer = analyzer;
        this.format = format;
        this.expand = expand;
        this.lenient = lenient;
    }

    private Stamp stamp() throws IOException {
        BasicFileAttributes attrs = Files.readAttributes(path, BasicFileAttributes.class);
        return new Stamp(attrs.lastModifiedTime(), attrs.size(), attrs.fileKey());
    }

    @Override
    public synchronized boolean isNeedReloadSynonymMap() throws IOException {
        try {
            return retry || !stamp().equals(committed);
        } catch (IOException e) {
            retry = true;
            throw e;
        }
    }

    @Override
    public synchronized SynonymMap reloadSynonymMap() throws IOException {
        retry = true;
        Stamp before = stamp();
        SynonymMap map;
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            map = SynonymRuleParser.parse(reader, format, expand, lenient, analyzer);
        }
        if (!before.equals(stamp())) {
            throw new IOException("Synonym file changed while being read; retry on next poll");
        }
        committed = before;
        retry = false;
        return map;
    }

    private static final class Stamp {
        private final FileTime modified;
        private final long size;
        private final Object key;

        private Stamp(FileTime modified, long size, Object key) {
            this.modified = modified;
            this.size = size;
            this.key = key;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof Stamp)) {
                return false;
            }
            Stamp that = (Stamp) other;
            return size == that.size && Objects.equals(modified, that.modified) && Objects.equals(key, that.key);
        }

        @Override
        public int hashCode() {
            return Objects.hash(modified, size, key);
        }
    }
}
