package com.wtsend.backend.libs.mapper;

import org.springframework.stereotype.Component;

import com.wtsend.backend.dto.response.LastMessage;
import com.wtsend.backend.dto.response.MessageResponse;
import com.wtsend.backend.dto.response.Sender;
import com.wtsend.backend.libs.utils.UserUtils;
import com.wtsend.backend.model.Message;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@Component
public class MessageMapper {

  private final UserUtils userUtils;
  private final MediaMapper mediaMapper;

  public LastMessage toLastMessage(Message message) {
    return LastMessage.builder().id(message.getId()).content(message.getContent())
        .createdAt(message.getCreatedAt()).updatedAt(message.getUpdatedAt())
        .sender(Sender.builder().id(message.getSender().getId())
            .avatarUrl(message.getSender().getAvatarUrl())
            .displayName(message.getSender().getDisplayName()).build())
        .media(null)
        .build();
  }

  public MessageResponse toResponse(Message message) {
    if (message == null)
      return null;

    return MessageResponse.builder()
        .id(message.getId())
        .content(message.getContent())
        .sender(userUtils.toSender(message
            .getSender()))
        .conversationId(message.getConversation().getId())

        .media(
            mediaMapper.toResponse(message.getMedia()))
        .createdAt(message.getCreatedAt())
        .updatedAt(message.getUpdatedAt())
        .build();
  }

}
