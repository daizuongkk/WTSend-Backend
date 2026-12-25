package com.wtsend.backend.services.interfaces;

import java.util.List;

import org.springframework.stereotype.Service;

import com.wtsend.backend.dto.request.CreateConversationRequest;
import com.wtsend.backend.dto.response.ConversationResponse;
import com.wtsend.backend.model.Conversation;
import com.wtsend.backend.model.User;

@Service
public interface IConversationService {

  List<ConversationResponse> getConversations(String userId);

  ConversationResponse createConversation(CreateConversationRequest request, String userId);

  List<Long> getConversationIdsByUserId(String userId);

  void markAsSeen(Long conversationId, String userId);

  Conversation createNewDirectConversation(User referenceById, User referenceById2);

}
