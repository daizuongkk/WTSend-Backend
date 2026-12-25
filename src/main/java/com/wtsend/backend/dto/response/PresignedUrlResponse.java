package com.wtsend.backend.dto.response;

import java.time.Duration;

import org.springframework.http.HttpMethod;

import lombok.Builder;

@Builder
public record PresignedUrlResponse(

    String key,
    String url,
    HttpMethod method,
    Duration expiresInMinutes

) {

}
