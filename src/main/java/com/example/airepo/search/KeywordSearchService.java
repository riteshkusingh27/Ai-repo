package com.example.airepo.search;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
class KeywordSearchService {

    private static final Pattern TERM = Pattern.compile("[a-zA-Z0-9_]{2,80}");
    private static final Set<String> STOP = Set.of("what", "how", "why", "where", "when", "which", "the", "does",
            "do", "are", "is", "of", "in", "to", "and", "with", "this", "code", "please", "can", "you");

    private final JdbcClient jdbc;

    KeywordSearchService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<SearchResult> search(SearchSnapshot snapshot, String question, int limit) {
        String terms = TERM.matcher(question).results().map(match -> match.group().toLowerCase(Locale.ROOT))
                .filter(term -> !STOP.contains(term)).distinct().limit(20).collect(Collectors.joining(" | "));
        if (terms.isEmpty()) {
            return List.of();
        }
        return jdbc.sql("""
                WITH keywords AS (SELECT to_tsquery('simple', :terms) AS query)
                SELECT c.id, f.path, c.content, c.start_line, c.end_line, c.class_name, c.symbol_name,
                    ts_rank(c.search_terms, keywords.query) + ts_rank(f.search_terms, keywords.query) * 0.5
                    + CASE WHEN LOWER(c.symbol_name) = :exact OR LOWER(c.class_name) = :exact THEN 2 ELSE 0 END AS score
                FROM code_chunks c JOIN source_files f ON c.source_file_id = f.id CROSS JOIN keywords
                WHERE f.snapshot_id = :snapshot AND (c.search_terms @@ keywords.query OR f.search_terms @@ keywords.query)
                ORDER BY score DESC, c.id LIMIT :limit
                """).param("terms", terms).param("exact", question.strip().toLowerCase(Locale.ROOT))
                .param("snapshot", snapshot.id()).param("limit", limit)
                .query((row, number) -> SemanticSearchService.result(row, null, null, row.getDouble("score")))
                .list();
    }
}
