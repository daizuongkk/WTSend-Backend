package com.wtsend.backend.dto;

import java.time.Instant;
import java.util.Map;

import org.springframework.http.HttpMethod;

import lombok.Builder;

@Builder
public record PresignedUrl(
    String key,
    String url,
    HttpMethod method,
    Map<String, String> headers,
    Instant expiresAt) {
}