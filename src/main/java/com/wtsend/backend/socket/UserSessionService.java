package com.wtsend.backend.socket;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Service;

import com.corundumstudio.socketio.SocketIOClient;
import com.wtsend.backend.common.exception.AppException;
import com.wtsend.backend.dto.response.UserResponse;
import com.wtsend.backend.services.ConversationService;
import com.wtsend.backend.services.UserService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class UserSessionService {
  private final UserService userService;
  private final RedisPresenceStore onlineUsers;
  private final ConversationService conversationService;
  private final PresenceAnnouncer announcer;

  public void onClientConnected(Object authToken, SocketIOClient client) {
    if (authToken == null) {
      client.disconnect();
      return;
    }
    String userId = authToken.toString();
    UserResponse user;
    try {

      user = userService.findById(userId);
    } catch (AppException e) {
      log.warn("Rejecting socket {}: no user for id {}", client.getSessionId(), userId);
      client.disconnect();
      return;
    }
    client.set("user", user);

    client.joinRoom(SocketRooms.user(user.id()));

    boolean cameOnline = onlineUsers.add(user.id(), client.getSessionId(),
        user.showOnlineStatus());
    log.info("{} connected with socket {}", user.username(), client.getSessionId());

    List<String> audience = announcer.audienceFor(user.id());

    Set<String> visible = new LinkedHashSet<>(audience);
    visible.retainAll(onlineUsers.onlineUserIds());
    client.sendEvent("online-users", visible);

    if (cameOnline && user.showOnlineStatus())
      announcer.announce(user.id(), audience, true);
  }

  public void onClientDisconnected(SocketIOClient client) {
    UserResponse user = client.get("user");
    if (user == null)
      return;

    if (onlineUsers.remove(user.id(), client.getSessionId()))
      announcer.announce(user.id(), false);

    log.info("{} disconnected.", user.username());
  }

  public void subscribeUserToConversations(SocketIOClient client) {
    UserResponse user = client.get("user");
    if (user == null)
      return;

    List<Long> conversationIds = conversationService.getConversationIdsByUserId(user.id());
    if (conversationIds == null || conversationIds.isEmpty())
      return;

    conversationIds.forEach(ci -> {
      client.joinRoom(SocketRooms.conversation(ci));
      log.info("{} joined to room {} ", user.username(), ci);
    });
  }

}
