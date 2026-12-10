package com.wtsend.backend.dto.response;

import lombok.Builder;

@Builder
public record AttachmentResponse(
    PresignedUrlResponse presignedUrlResponse,
    Long messageId

) {

}
