package com.wtsend.backend.dto.response;

import com.wtsend.backend.dto.PresignedUrl;

import lombok.Builder;

@Builder
public record AttachmentResponse(
    PresignedUrl presignedUrlResponse,
    Long messageId

) {

}
