package com.wtsend.backend.dto.request;

import jakarta.validation.constraints.NotBlank;

public record PresignedDownloadRequest(
    @NotBlank(message = "Presigned download key is required") String key) {

}
