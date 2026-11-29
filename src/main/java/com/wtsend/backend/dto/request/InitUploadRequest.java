package com.wtsend.backend.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * InitUploadRequest
 */
public record InitUploadRequest(

    @NotBlank String fileName,
    @NotBlank String contentType,
    @NotNull Long size

) {

}
