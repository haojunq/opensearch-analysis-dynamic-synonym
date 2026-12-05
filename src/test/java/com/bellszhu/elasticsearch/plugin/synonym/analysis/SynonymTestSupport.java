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
import java.io.StringReader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.apache.lucene.analysis.Analyzer;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.core.WhitespaceAnalyzer;
import org.apache.lucene.analysis.core.WhitespaceTokenizer;
import org.apache.lucene.analysis.synonym.SynonymMap;
import org.apache.lucene.analysis.tokenattributes.*;
import org.opensearch.common.settings.Settings;
import org.opensearch.env.Environment;
import org.opensearch.index.analysis.TokenFilterFactory;

final class SynonymTestSupport {
    static Environment environment(Path root) {
        return new Environment(Settings.builder().put("path.home", root).build(), root);
    }

    static SynonymMap map(String rules) throws IOException {
        try (Analyzer analyzer = new WhitespaceAnalyzer()) {
            return SynonymRuleParser.parse(new StringReader(rules), "", true, false, analyzer);
        }
    }

    static Analyzer analyzer(boolean graph, Supplier<SynonymMap> maps) {
        return analyzer(new TokenFilterFactory() {
            public String name() { return "test"; }
            public TokenStream create(TokenStream input) {
                return graph ? new DynamicSynonymGraphFilter(input, maps, false)
                    : new DynamicSynonymFilter(input, maps, false);
            }
        });
    }

    static Analyzer analyzer(TokenFilterFactory factory) {
        return new Analyzer() {
            protected TokenStreamComponents createComponents(String field) {
                WhitespaceTokenizer tokenizer = new WhitespaceTokenizer();
                return new TokenStreamComponents(tokenizer, factory.create(tokenizer));
            }
        };
    }

    static List<String> terms(Analyzer analyzer, String text) throws IOException {
        return tokens(analyzer, text).stream().map(Token::term).collect(Collectors.toList());
    }

    static List<Token> tokens(Analyzer analyzer, String text) throws IOException {
        try (TokenStream stream = analyzer.tokenStream("field", text)) {
            stream.reset();
            List<Token> result = drain(stream);
            stream.end();
            return result;
        }
    }

    static List<Token> drain(TokenStream stream) throws IOException {
        List<Token> result = new ArrayList<>();
        CharTermAttribute term = stream.addAttribute(CharTermAttribute.class);
        TypeAttribute type = stream.addAttribute(TypeAttribute.class);
        PositionIncrementAttribute inc = stream.addAttribute(PositionIncrementAttribute.class);
        PositionLengthAttribute len = stream.addAttribute(PositionLengthAttribute.class);
        OffsetAttribute offset = stream.addAttribute(OffsetAttribute.class);
        while (stream.incrementToken()) {
            result.add(new Token(term.toString(), type.type(), inc.getPositionIncrement(),
                len.getPositionLength(), offset.startOffset(), offset.endOffset()));
        }
        return result;
    }

    static final class Token {
        private final String term;
        private final String type;
        private final int increment;
        private final int length;
        private final int start;
        private final int end;

        Token(String term, String type, int increment, int length, int start, int end) {
            this.term = term;
            this.type = type;
            this.increment = increment;
            this.length = length;
            this.start = start;
            this.end = end;
        }

        String term() {
            return term;
        }

        int length() {
            return length;
        }

        int start() {
            return start;
        }

        int end() {
            return end;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof Token)) {
                return false;
            }
            Token that = (Token) other;
            return increment == that.increment && length == that.length && start == that.start && end == that.end
                && Objects.equals(term, that.term) && Objects.equals(type, that.type);
        }

        @Override
        public int hashCode() {
            return Objects.hash(term, type, increment, length, start, end);
        }
    }
}
