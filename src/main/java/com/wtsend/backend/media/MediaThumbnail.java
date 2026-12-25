package com.wtsend.backend.media;

public record MediaThumbnail(
    byte[] content,
    String contentType,
    String extension) {
}