package com.wtsend.backend.media.video;

public record VideoMetadata(
    int width,
    int height,
    long durationMs,
    String codec) {
}