package com.example.airepo.chat;

import com.example.airepo.search.SearchResult;
import com.example.airepo.search.SearchSnapshot;
import org.springframework.ai.tokenizer.JTokkitTokenCountEstimator;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Component
class ContextBuilder {

    private static final Pattern NEW_LINE = Pattern.compile("\\R");

    private final ObjectMapper mapper;
    private final RagProperties limits;
    private final PromptBuilder prompts;
    private final JTokkitTokenCountEstimator tokens = new JTokkitTokenCountEstimator();

    ContextBuilder(ObjectMapper mapper, RagProperties limits, PromptBuilder prompts) {
        this.mapper = mapper;
        this.limits = limits;
        this.prompts = prompts;
    }

    Context build(SearchSnapshot snapshot, List<SearchResult> ranked, String question) {
        var excerpts = new ArrayList<Excerpt>();
        var citations = new ArrayList<SourceCitation>();
        var seen = new java.util.HashSet<UUID>();
        for (SearchResult result : ranked) {
            if (!seen.add(result.chunkId()) || overlaps(citations, result)) {
                continue;
            }
            String id = "S" + (excerpts.size() + 1);
            String text = fittingText(snapshot, result, id, question, excerpts);
            if (text.isBlank()) {
                continue;
            }
            Excerpt excerpt = excerpt(snapshot, result, id, text);
            excerpts.add(excerpt);
            citations.add(new SourceCitation(id, excerpt.path(), excerpt.startLine(), excerpt.endLine(),
                    excerpt.commit(), sourceUrl(snapshot, excerpt)));
        }
        return new Context(mapper.writeValueAsString(excerpts), List.copyOf(citations));
    }

    private String fittingText(SearchSnapshot snapshot, SearchResult result, String id, String question,
                               List<Excerpt> excerpts) {
        String text = result.content();
        int lower = 0;
        int upper = text.length();
        while (lower < upper) {
            int middle = (lower + upper + 1) / 2;
            Excerpt candidate = excerpt(snapshot, result, id, prefix(text, middle));
            excerpts.add(candidate);
            int size = tokens.estimate(PromptBuilder.INSTRUCTIONS)
                    + tokens.estimate(prompts.questionAndContext(question, mapper.writeValueAsString(excerpts)));
            excerpts.removeLast();
            if (size + limits.answerTokens() + 128 <= limits.contextTokens()) {
                lower = middle;
            } else {
                upper = middle - 1;
            }
        }
        return prefix(text, lower);
    }

    private static String prefix(String text, int length) {
        int end = length;
        if (end > 0 && end < text.length() && Character.isHighSurrogate(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(0, end);
    }

    private static Excerpt excerpt(SearchSnapshot snapshot, SearchResult result, String id, String text) {
        int end = result.startLine() + (int) NEW_LINE.matcher(text.stripTrailing()).results().count();
        return new Excerpt(id, snapshot.owner() + "/" + snapshot.repositoryName(), snapshot.commitSha(),
                result.filePath(), result.startLine(), Math.min(result.endLine(), end), text);
    }

    private static boolean overlaps(Collection<SourceCitation> excerpts, SearchResult result) {
        return excerpts.stream().anyMatch(existing -> {
            if (!existing.filePath().equals(result.filePath())) {
                return false;
            }
            int common = Math.min(existing.endLine(), result.endLine()) - Math.max(existing.startLine(), result.startLine()) + 1;
            int shortest = Math.min(existing.endLine() - existing.startLine(), result.endLine() - result.startLine()) + 1;
            return common > 0 && (double) common / shortest >= 0.6;
        });
    }

    private static String sourceUrl(SearchSnapshot snapshot, Excerpt excerpt) {
        String path = List.of(excerpt.path().split("/")).stream()
                .map(part -> URLEncoder.encode(part, StandardCharsets.UTF_8).replace("+", "%20"))
                .collect(Collectors.joining("/"));
        return "https://github.com/" + excerpt.repository() + "/blob/" + snapshot.commitSha() + "/"
                + path + "#L" + excerpt.startLine() + "-L" + excerpt.endLine();
    }

    record Excerpt(String id, String repository, String commit, String path, int startLine, int endLine, String content) {}
    record Context(String json, List<SourceCitation> sources) {}
}
