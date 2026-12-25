package com.wtsend.backend.services;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.wtsend.backend.dto.request.CreateConversationRequest;
import com.wtsend.backend.dto.response.ConversationResponse;
import com.wtsend.backend.event.ConversationCreatedEvent;
import com.wtsend.backend.event.ConversationReadEvent;
import com.wtsend.backend.common.exception.AppException;
import com.wtsend.backend.common.exception.ErrorCode;
import com.wtsend.backend.libs.mapper.ConversationMapper;
import com.wtsend.backend.libs.mapper.MessageMapper;
import com.wtsend.backend.model.Conversation;
import com.wtsend.backend.model.GroupInfo;
import com.wtsend.backend.model.Message;
import com.wtsend.backend.model.Participant;
import com.wtsend.backend.model.User;
import com.wtsend.backend.model.enums.ConversationType;
import com.wtsend.backend.repository.ConversationRepository;
import com.wtsend.backend.repository.FriendRepository;
import com.wtsend.backend.repository.ParticipantRepository;
import com.wtsend.backend.repository.UserRepository;
import com.wtsend.backend.services.interfaces.IConversationService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ConversationService implements IConversationService {

  private final MessageMapper messageMapper;
  private final ConversationRepository conversationRepo;
  private final UserRepository userRepository;
  private final FriendRepository friendRepo;
  private final ConversationMapper conversationMapper;
  private final ParticipantRepository participantRepo;
  private final ApplicationEventPublisher eventPublisher;

  @Override
  @Transactional(readOnly = true)
  public List<Long> getConversationIdsByUserId(String userId) {
    return conversationRepo.getConversationId(userId);
  }

  @Override

  @Transactional(readOnly = true)
  public List<ConversationResponse> getConversations(String userId) {
    List<Conversation> conversations = conversationRepo.findConversations(userId);

    return conversations.stream()
        .map(conversationMapper::toResponse).toList();
  }

  @Override

  @Transactional
  public ConversationResponse createConversation(CreateConversationRequest request, String userId) {
    ConversationType type = request.type();
    String name = request.name();

    List<String> memberIds = request.memberIds().stream().distinct().toList();

    if (type.equals(ConversationType.DIRECT) && memberIds.size() > 1)
      throw new AppException(ErrorCode.CONVERSATION_INVALID_TYPE)
          .withDetail("DIRECT with " + memberIds.size() + " members");

    User user = userRepository.findById(userId)
        .orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND).withDetail("id=" + userId));

    List<User> strangers = friendRepo.findNonFriendsAmong(userId, memberIds);
    if (!strangers.isEmpty())
      throw new AppException(ErrorCode.CANNOT_CONVERSE_WITH_STRANGER)
          .withDetail("memberIds=" + strangers.stream().map(u -> u.getId()).toList());

    List<User> members = userRepository.findAllById(memberIds);
    if (members.size() != memberIds.size()) {
      List<String> found = members.stream().map(u -> u.getId()).toList();

      throw new AppException(ErrorCode.USER_NOT_FOUND)
          .withDetail("memberIds not found=" + memberIds.stream().filter(id -> !found.contains(id)).toList());
    }

    Conversation conversation = type.equals(ConversationType.DIRECT) ? createDirectConversation(user, members)
        : createGroupConversation(user, members, name);
    conversationRepo.save(conversation);

    ConversationResponse response = conversationMapper.toResponse(conversation);

    List<String> recipients = conversation.getParticipants().stream()
        .map(participant -> participant.getUser().getId())
        .toList();
    eventPublisher.publishEvent(new ConversationCreatedEvent(response, recipients));

    return response;
  }

  @Override
  @Transactional
  public void markAsSeen(Long conversationId, String userId) {

    Conversation conversation = conversationRepo.findByIdWithGraph(conversationId)
        .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_FOUND).withDetail("id=" + conversationId));

    if (participantRepo.findByConversationIdAndUserId(conversation.getId(), userId).isEmpty())
      throw new AppException(ErrorCode.CONVERSATION_ACCESS_DENIED)
          .withDetail("conversationId=" + conversationId + " userId=" + userId);

    if (conversation.getLastMessage() == null)
      return;

    Message lastMessage = conversation.getLastMessage();
    String lastSenderId = lastMessage.getSender().getId();

    participantRepo.markSeen(conversation.getId(), userId, lastMessage, Instant.now());

    if (lastSenderId.equals(userId))
      return;

    Conversation afterRead = conversationRepo.findByIdWithGraph(conversationId)
        .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_FOUND).withDetail("id=" + conversationId));

    eventPublisher.publishEvent(new ConversationReadEvent(
        conversationMapper.toResponse(afterRead),
        messageMapper.toLastMessage(afterRead.getLastMessage())));

  }

  public Conversation createNewDirectConversation(User sender, User recipient) {
    Conversation convo = new Conversation();
    convo.setType(ConversationType.DIRECT);

    Participant p1 = createParticipant(sender, convo);

    Participant p2 = createParticipant(recipient, convo);

    convo.setDirectKey(Conversation.directKeyOf(sender.getId(), recipient.getId()));
    convo.setParticipants(new ArrayList<>(List.of(p1, p2)));

    return convo;
  }

  public Participant createParticipant(User user, Conversation convo) {
    return Participant.builder()
        .user(user)
        .conversation(convo)
        .unreadCounts(0L)
        .joinedAt(Instant.now())
        .build();
  }

  private Conversation createDirectConversation(User user, List<User> members) {
    User participant = members.get(0);

    if (participant.getId().equals(user.getId())) {
      throw new AppException(ErrorCode.CANNOT_CONVERSE_WITH_SELF);
    }

    return conversationRepo
        .findByDirectKey(Conversation.directKeyOf(user.getId(), participant.getId()))
        .orElseGet(() -> createNewDirectConversation(user, participant));
  }

  private Conversation createGroupConversation(User user, List<User> users, String name) {

    if (name == null || name.isBlank()) {
      name = "Nhóm của " + user.getDisplayName().split(" ")[0];
    }

    List<Participant> participants = new ArrayList<>();
    Conversation conversation = new Conversation();
    conversation.setType(ConversationType.GROUP);
    for (User u : users) {
      Participant p = createParticipant(u, conversation);
      participants.add(p);
    }
    participants.add(createParticipant(user, conversation));
    conversation.setParticipants(participants);

    GroupInfo groupInfo = GroupInfo.builder().conversation(conversation).name(name).creator(user)
        .build();
    conversation.setGroup(groupInfo);

    return conversation;
  }

}
