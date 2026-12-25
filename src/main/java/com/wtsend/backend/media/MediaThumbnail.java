package com.wtsend.backend.media;

import com.google.common.net.MediaType;

public record MediaThumbnail(
    byte[] content,
    MediaType contentType,
    String extension) {
}