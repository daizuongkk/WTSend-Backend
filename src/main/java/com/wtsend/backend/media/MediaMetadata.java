package com.wtsend.backend.media;

import lombok.Builder;

@Builder
public record MediaMetadata(
    Integer width,
    Integer height,
    Long durationMs,
    Integer pageCount) {
}