package com.wtsend.backend.dto.request;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record InitUploadRequest(
    @NotBlank String fileName,
    @NotNull UUID clientMediaId,
    @NotBlank String contentType,
    @Positive long size) {
}