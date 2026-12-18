package com.example.airepo.chat;

import java.util.List;

public record MessagePage(List<MessageResponse> messages, Long nextBefore) {}
