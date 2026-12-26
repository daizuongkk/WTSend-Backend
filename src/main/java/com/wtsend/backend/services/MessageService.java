package com.wtsend.backend.services;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.wtsend.backend.common.exception.AppException;
import com.wtsend.backend.common.exception.ErrorCode;
import com.wtsend.backend.dto.MessageType;
import com.wtsend.backend.dto.request.SendDirectMessageRequest;
import com.wtsend.backend.dto.request.SendGroupMessageRequest;
import com.wtsend.backend.dto.response.AttachmentResponse;
import com.wtsend.backend.dto.response.ConversationResponse;
import com.wtsend.backend.dto.response.MessageResponse;
import com.wtsend.backend.dto.response.MessagesResponse;
import com.wtsend.backend.event.NewMessageEvent;
import com.wtsend.backend.libs.MessageCursor;
import com.wtsend.backend.libs.mapper.ConversationMapper;
import com.wtsend.backend.libs.mapper.MessageMapper;
import com.wtsend.backend.model.Conversation;
import com.wtsend.backend.model.Media;
import com.wtsend.backend.model.Message;
import com.wtsend.backend.model.enums.ConversationType;
import com.wtsend.backend.repository.ConversationRepository;
import com.wtsend.backend.repository.FriendRepository;
import com.wtsend.backend.repository.MessageRepository;
import com.wtsend.backend.repository.ParticipantRepository;
import com.wtsend.backend.repository.UserRepository;
import com.wtsend.backend.services.interfaces.IConversationService;
import com.wtsend.backend.services.interfaces.IMediaService;
import com.wtsend.backend.services.interfaces.IMessageService;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;

@Service
@Transactional
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class MessageService implements IMessageService {

  ConversationMapper conversationMapper;
  UserRepository userRepository;
  ConversationRepository conversationRepo;
  MessageRepository messageRepo;
  FriendRepository friendRepo;
  MessageMapper messageMapper;
  ParticipantRepository participantRepo;
  ApplicationEventPublisher applicationEventPublisher;
  IConversationService conversationService;
  IMediaService mediaService;

  @Override
  @Retryable(retryFor = PessimisticLockingFailureException.class, maxAttempts = 3, backoff = @Backoff(delay = 100, multiplier = 2, random = true))
  public MessageResponse sendDirectMessage(
      SendDirectMessageRequest request,
      String senderId) {

    String recipientId = request.recipientId();

    if (senderId.equals(recipientId)) {
      throw new AppException(
          ErrorCode.CANNOT_CONVERSE_WITH_SELF);
    }

    if (!friendRepo.existsFriendship(senderId, recipientId)) {
      throw new AppException(ErrorCode.NOT_FRIENDS);
    }

    Conversation conversation = request.conversationId() == null
        ? findOrCreateDirect(senderId, recipientId)
        : verifyExistingDirect(
            request.conversationId(),
            senderId,
            recipientId);

    return persistMessage(
        conversation,
        senderId,
        new MessageCommand(
            request.clientMessageId(),
            request.type(),
            request.content(),
            request.mediaId()));
  }

  @Override
  @Retryable(retryFor = PessimisticLockingFailureException.class, maxAttempts = 3, backoff = @Backoff(delay = 100, multiplier = 2, random = true))
  public MessageResponse sendGroupMessage(
      SendGroupMessageRequest request,
      String senderId) {

    Long conversationId = request.conversationId();

    Conversation conversation = conversationRepo
        .findById(conversationId)
        .orElseThrow(() -> new AppException(
            ErrorCode.CONVERSATION_NOT_FOUND));

    if (conversation.getType() != ConversationType.GROUP) {
      throw new AppException(
          ErrorCode.CONVERSATION_INVALID_TYPE);
    }

    ensureParticipant(conversationId, senderId);

    return persistMessage(
        conversation,
        senderId,
        new MessageCommand(
            request.clientMessageId(),
            request.type(),
            request.content(),
            request.mediaId()));
  }

  private Media resolveMedia(UUID mediaId, String senderId) {
    if (mediaId == null)
      return null;

    Media m = mediaService.getSendableForUpdate(senderId, mediaId);

    if (messageRepo.existsByMediaId(mediaId))
      throw new AppException(ErrorCode.MEDIA_ALREADY_USED);

    return m;
  }

  private Conversation findOrCreateDirect(String senderId, String recipientId) {
    return conversationRepo.findByDirectKey(Conversation.directKeyOf(senderId, recipientId))
        .orElseGet(() -> conversationRepo.save(conversationService.createNewDirectConversation(
            userRepository.getReferenceById(senderId),
            userRepository.getReferenceById(recipientId))));
  }

  private Conversation verifyExistingDirect(
      Long conversationId,
      String senderId,
      String recipientId) {

    String directKey = Conversation.directKeyOf(
        senderId, recipientId);

    return conversationRepo
        .findByIdAndDirectKeyAndType(
            conversationId,
            directKey,
            ConversationType.DIRECT)
        .orElseThrow(() -> new AppException(
            ErrorCode.CONVERSATION_NOT_FOUND)
            .withDetail("id=" + conversationId));
  }

  private MessageResponse publishNewMessage(Conversation conversation, Message message, String senderId) {
    MessageResponse messageDto = messageMapper.toResponse(message);

    Long conversationId = updateConversationState(message, senderId);

    ConversationResponse conversationDto = conversationMapper.toResponse(
        conversationRepo.findByIdWithGraph(conversationId)
            .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_FOUND)
                .withDetail("id=" + conversationId)));

    applicationEventPublisher.publishEvent(new NewMessageEvent(conversationDto, messageDto));

    return messageDto;
  }

  private Long updateConversationState(
      Message message,
      String senderId) {

    Long conversationId = message.getConversation().getId();

    conversationRepo.updateLastMessage(
        conversationId,
        message.getCreatedAt(),
        message.getId());

    participantRepo.incrementUnreadCountsForOthers(conversationId, senderId);

    participantRepo.resetUnreadCountForSender(conversationId, senderId);

    return conversationId;
  }

  @Override
  @Transactional(readOnly = true)
  public MessagesResponse getMessages(
      Long conversationId,
      String userId,
      int limit,
      String cursor) {

    ensureParticipant(conversationId, userId);

    MessageCursor position = MessageCursor.parse(cursor);
    Pageable pageable = PageRequest.of(0, limit + 1);

    List<Message> messages = position == null
        ? messageRepo.findNewestPage(
            conversationId, pageable)
        : messageRepo.findPageOlderThan(
            conversationId,
            position.createdAt(),
            position.id(),
            pageable);

    boolean hasMore = messages.size() > limit;

    List<Message> page = hasMore
        ? messages.subList(0, limit)
        : messages;

    String nextCursor = hasMore
        ? encodeCursor(page.getLast())
        : null;

    return MessagesResponse.builder()
        .messages(page.reversed().stream()
            .map(messageMapper::toResponse)
            .toList())
        .nextCursor(nextCursor)
        .build();
  }

  private String encodeCursor(Message message) {
    return new MessageCursor(
        message.getCreatedAt(),
        message.getId())
        .encode();
  }

  private void ensureParticipant(
      Long conversationId,
      String userId) {

    if (!participantRepo.existsByConversationIdAndUserId(
        conversationId, userId)) {

      throw new AppException(
          ErrorCode.CONVERSATION_ACCESS_DENIED)
          .withDetail(
              "conversationId=" + conversationId
                  + " userId=" + userId);
    }
  }

  private record MessageCommand(
      UUID clientMessageId,
      MessageType type,
      String content,
      UUID mediaId) {
  }

  @Override
  @Transactional(readOnly = true)
  public AttachmentResponse getAttachmentUrl(
      Long messageId,
      String userId) {

    Message message = messageRepo
        .findViewableWithMedia(messageId, userId)
        .orElseThrow(() -> new AppException(
            ErrorCode.MESSAGE_NOT_FOUND));

    Media media = message.getMedia();

    if (media == null) {
      throw new AppException(
          ErrorCode.MEDIA_NOT_FOUND);
    }

    return AttachmentResponse.builder()
        .messageId(messageId)
        .presignedUrl(mediaService.presignDownload(media))
        .build();
  }

  private MessageResponse persistMessage(
      Conversation conversation,
      String senderId,
      MessageCommand command) {

    var existing = messageRepo
        .findByConversationIdAndSender_IdAndClientMessageId(
            conversation.getId(),
            senderId,
            command.clientMessageId());

    if (existing.isPresent()) {
      return messageMapper.toResponse(existing.get());
    }

    Message message = messageRepo.save(
        Message.builder()
            .sender(userRepository.getReferenceById(senderId))
            .conversation(conversation)
            .type(command.type())
            .clientMessageId(command.clientMessageId())
            .content(command.content())
            .media(resolveMedia(command.mediaId(), senderId))
            .build());

    return publishNewMessage(
        conversation, message, senderId);
  }

}
