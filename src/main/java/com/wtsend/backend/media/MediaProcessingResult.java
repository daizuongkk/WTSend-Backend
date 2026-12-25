package com.wtsend.backend.media;

import lombok.Builder;

@Builder
public record MediaProcessingResult(
    MediaMetadata metadata,
    MediaThumbnail thumbnail) {
}