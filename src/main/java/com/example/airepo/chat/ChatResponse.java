package com.example.airepo.chat;

import java.util.List;

public record ChatResponse(String answer, List<SourceCitation> sources) {}
