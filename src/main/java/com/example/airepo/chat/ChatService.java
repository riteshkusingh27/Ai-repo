package com.example.airepo.chat;

import com.example.airepo.ai.LlmService;
import com.example.airepo.search.HybridSearchService;
import com.example.airepo.search.SearchMode;
import com.example.airepo.search.SearchSnapshotResolver;
import org.springframework.stereotype.Service;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
class ChatService {

    static final String INSUFFICIENT = "I could not find sufficient repository evidence to answer that question.";
    private static final Pattern CITATION = Pattern.compile("\\[(S\\d+)]");

    private final SearchSnapshotResolver snapshots;
    private final HybridSearchService search;
    private final ContextBuilder contexts;
    private final PromptBuilder prompts;
    private final LlmService models;
    private final RagProperties limits;

    ChatService(SearchSnapshotResolver snapshots, HybridSearchService search, ContextBuilder contexts,
                PromptBuilder prompts, LlmService models, RagProperties limits) {
        this.snapshots = snapshots;
        this.search = search;
        this.contexts = contexts;
        this.prompts = prompts;
        this.models = models;
        this.limits = limits;
    }

    ChatResponse answer(UUID repository, ChatRequest request) {
        Prepared prepared = prepare(repository, request);
        if (prepared.context().sources().isEmpty()) {
            return new ChatResponse(INSUFFICIENT, List.of());
        }
        String raw = models.answer(PromptBuilder.INSTRUCTIONS, prepared.prompt());
        return grounded(raw, prepared.context().sources());
    }

    Prepared prepare(UUID repository, ChatRequest request) {
        var snapshot = snapshots.active(repository);
        String question = request.question().strip();
        var results = search.search(snapshot, question, limits.topK(), SearchMode.HYBRID);
        var context = contexts.build(snapshot, results, question);
        return new Prepared(context, prompts.questionAndContext(question, context.json()));
    }

    static ChatResponse grounded(String raw, List<SourceCitation> sources) {
        var available = sources.stream().map(SourceCitation::id).collect(Collectors.toSet());
        var found = new HashSet<String>();
        String answer = CITATION.matcher(raw).replaceAll(match -> {
            String id = match.group(1);
            if (!available.contains(id)) {
                return "";
            }
            found.add(id);
            return match.group();
        }).strip();
        if (found.isEmpty()) {
            return new ChatResponse(INSUFFICIENT, List.of());
        }
        return new ChatResponse(answer, sources.stream().filter(source -> found.contains(source.id())).toList());
    }

    record Prepared(ContextBuilder.Context context, String prompt) {}
}
