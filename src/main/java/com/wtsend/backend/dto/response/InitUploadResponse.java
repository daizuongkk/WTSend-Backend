package com.wtsend.backend.dto.response;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpMethod;

public record InitUploadResponse(
    UUID mediaId,
    String uploadUrl,
    HttpMethod method,
    Map<String, String> headers,
    Instant expiresAt) {
}