package com.wtsend.backend.services;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.retry.annotation.Backoff;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.wtsend.backend.common.exception.AppException;
import com.wtsend.backend.common.exception.ErrorCode;
import com.wtsend.backend.dto.request.SendDirectMessageRequest;
import com.wtsend.backend.dto.request.SendGroupMessageRequest;
import com.wtsend.backend.dto.response.AttachmentResponse;
import com.wtsend.backend.dto.response.ConversationResponse;
import com.wtsend.backend.dto.response.LastMessage;
import com.wtsend.backend.dto.response.MessageResponse;
import com.wtsend.backend.dto.response.MessagesResponse;
import com.wtsend.backend.dto.response.PresignedUrlResponse;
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
  MediaService mediaService;

  @Override
  public AttachmentResponse getAttachmentUrl(Long messageId, String userId) {
    Message m = messageRepo.findViewableWithMedia(messageId, userId)
        .orElseThrow(() -> new AppException(ErrorCode.MESSAGE_NOT_FOUND));

    return AttachmentResponse.builder()
        .presignedUrlResponse(mediaService.getPresignedUrl(m
            .getMedia()))
        .messageId(messageId)
        .build();
  }

  @Override
  @Retryable(retryFor = { CannotAcquireLockException.class,
      PessimisticLockingFailureException.class,
      // Losing the direct_key race: a retry re-reads and finds the winner.
      // Retry advice sits outside the transaction advice, so each attempt
      // gets a fresh transaction rather than reusing a rollback-only one.
      DataIntegrityViolationException.class }, maxAttempts = 3, backoff = @Backoff(delay = 100, multiplier = 2))
  public MessageResponse sendDirectMessage(SendDirectMessageRequest request, String senderId) {

    String recipientId = request.recipientId();

    if (senderId.equals(recipientId))
      throw new AppException(ErrorCode.CANNOT_CONVERSE_WITH_SELF).withDetail("senderId=" + senderId);

    if (!friendRepo.existsFriendship(senderId, recipientId))
      throw new AppException(ErrorCode.NOT_FRIENDS).withDetail("recipientId=" + recipientId);

    Conversation conversation = (request.conversationId() == null)
        ? findOrCreateDirect(senderId, recipientId)
        : verifyExistingDirect(request.conversationId(), senderId, recipientId);

    Optional<Message> dup = messageRepo.findByConversationIdAndSender_IdAndClientMessageId(
        conversation.getId(), senderId, request.clientMessageId());

    if (dup.isPresent())
      return messageMapper.toResponse(dup.get());

    Message message = messageRepo.save(Message.builder()
        .sender(userRepository.getReferenceById(senderId))
        .conversation(conversation)
        .type(request.type())
        .clientMessageId(request.clientMessageId())
        .content(request.content())
        .media(resolveMedia(request.mediaId(), senderId))
        .build());

    return publishNewMessage(conversation, message, senderId);
  }

  @Override
  @Retryable(retryFor = { CannotAcquireLockException.class,
      PessimisticLockingFailureException.class }, maxAttempts = 3, backoff = @Backoff(delay = 100, multiplier = 2))
  public MessageResponse sendGroupMessage(SendGroupMessageRequest request, String senderId) {
    Long conversationId = request.conversationId();

    // WithGraph because checkMembership walks the participants and their users,
    // and a group is where that N+1 actually hurt.
    Conversation conversation = conversationRepo.findById(conversationId)
        .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_FOUND).withDetail("id=" + conversationId));

    if (conversation.getType() != ConversationType.GROUP)
      throw new AppException(ErrorCode.CONVERSATION_INVALID_TYPE);

    participantRepo.existsByConversationIdAndUserId(conversationId, senderId);

    Message message = messageRepo.save(Message.builder()
        .sender(userRepository.getReferenceById(senderId))
        .conversation(conversation)
        .clientMessageId(request.clientMessageId())
        .content(request.content())
        .media(resolveMedia(request.mediaId(), senderId))
        .build());
    messageRepo.save(message);

    return publishNewMessage(conversation, message, senderId);
  }

  private Media resolveMedia(UUID mediaId, String senderId) {
    if (mediaId == null)
      return null;

    Media m = mediaService.getSendable(senderId, mediaId);

    if (messageRepo.existsByMediaId(mediaId))
      throw new AppException(ErrorCode.MEDIA_NOT_READY);

    return m;
  }

  private Conversation findOrCreateDirect(String senderId, String recipientId) {
    return conversationRepo.findByDirectKey(Conversation.directKeyOf(senderId, recipientId))
        .orElseGet(() -> conversationRepo.save(conversationService.createNewDirectConversation(
            userRepository.getReferenceById(senderId),
            userRepository.getReferenceById(recipientId))));
  }

  private Conversation verifyExistingDirect(Long id, String a, String b) {
    if (conversationRepo.isMembersOf(id, ConversationType.DIRECT, a, b))
      return conversationRepo.getReferenceById(id);
    Conversation c = conversationRepo.findById(id).orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_FOUND)
        .withDetail("id=" + id));
    if (c.getType() != ConversationType.DIRECT)
      throw new AppException(ErrorCode.CONVERSATION_INVALID_TYPE);

    return c;
  }

  /**
   * Applies the counter updates as atomic SQL, then maps the conversation from
   * a fresh read and hands the DTOs to the AFTER_COMMIT listener.
   *
   * <p>
   * The order matters and used to be the other way round. Mapping first meant
   * {@code ParticipantResponse.unreadCounts} was always one increment behind --
   * permanently, for every message: the recipient's {@code new-message} payload
   * said 0 when the row said 1, and said 9 on the tenth message. A client that
   * trusted the payload showed no badge until the next full reload.
   *
   * <p>
   * The message DTOs are still mapped first, because the bulk updates below
   * clear the persistence context and {@code message} would be detached with
   * lazy associations after them.
   */
  private MessageResponse publishNewMessage(Conversation conversation, Message message, String senderId) {
    MessageResponse messageDto = messageMapper.toResponse(message);
    LastMessage lastMessageDto = messageMapper.toLastMessage(message);
    Instant sentAt = message.getCreatedAt();

    Long conversationId = conversation.getId();
    conversationRepo.updateLastMessage(conversationId, sentAt, message.getId());
    participantRepo.incrementUnreadCountsForOthers(conversationId, senderId);
    participantRepo.resetUnreadCountForSender(conversationId, senderId);

    // Re-read after the counters, with the graph the mapper walks.
    ConversationResponse conversationDto = conversationMapper.toResponse(
        conversationRepo.findByIdWithGraph(conversationId)
            .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_FOUND)
                .withDetail("id=" + conversationId)));
    // conversationDto.setLastMessage(lastMessageDto);
    // conversationDto.setLastMessageAt(sentAt);

    applicationEventPublisher.publishEvent(new NewMessageEvent(conversationDto, messageDto));

    // Returned to the sender so the client can swap its optimistic bubble for the
    // real row. Without an id it had to guess which echo belonged to which send.
    return messageDto;
  }

  @Override
  @Transactional(readOnly = true)
  public MessagesResponse getMessages(Long conversationId, String userId, int limit, String cursor) {

    if (participantRepo.findByConversationIdAndUserId(conversationId, userId).isEmpty())
      throw new AppException(ErrorCode.CONVERSATION_ACCESS_DENIED)
          .withDetail("conversationId=" + conversationId + " userId=" + userId);

    MessageCursor position = MessageCursor.parse(cursor);
    Pageable pageable = PageRequest.of(0, limit + 1);
    List<Message> messages = position != null
        ? messageRepo.findPageOlderThan(conversationId, position.createdAt(), position.id(), pageable)
        : messageRepo.findNewestPage(conversationId, pageable);

    String nextCursor = null;

    if (messages.size() > limit) {
      // Drop the probe row, then take the cursor from the last row we KEPT --
      // the next page queries strictly before the cursor, so using the probe
      // row would skip it permanently.
      messages = new ArrayList<>(messages.subList(0, limit));
      Message oldestKept = messages.get(limit - 1);
      nextCursor = new MessageCursor(oldestKept.getCreatedAt(), oldestKept.getId()).encode();
    }

    List<MessageResponse> messageResponses = messages.reversed().stream()
        .map(messageMapper::toResponse)
        .toList();

    return MessagesResponse.builder().messages(messageResponses).nextCursor(nextCursor).build();
  }

}
