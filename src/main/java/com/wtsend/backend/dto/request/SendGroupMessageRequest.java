package com.wtsend.backend.dto.request;

import java.util.UUID;

import com.wtsend.backend.dto.MessageType;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Builder;

@Builder
public record SendGroupMessageRequest(
    @NotNull(message = "Client message id is required") UUID clientMessageId,

    @NotNull(message = "Conversation Id is required") Long conversationId,

    /**
     * Bounded by messages.content, a MySQL TEXT: 65,535 bytes, which under
     * utf8mb4 is as few as 16,383 characters. Past that the insert failed with a
     * 500 rather than a 400.
     */
    @Size(max = 16000, message = "content is too long") String content,
    @NotNull(message = "Message type is required") MessageType type,
    UUID mediaId

) {
}