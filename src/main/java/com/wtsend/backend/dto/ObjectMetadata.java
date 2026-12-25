package com.wtsend.backend.dto;

public record ObjectMetadata(
    long contentLength,
    String contentType) {
}