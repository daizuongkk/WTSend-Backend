package com.wtsend.backend.socket;

import java.util.Collection;
import java.util.List;

import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import com.corundumstudio.socketio.SocketIOServer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wtsend.backend.dto.response.ConversationResponse;
import com.wtsend.backend.dto.response.ParticipantResponse;

import lombok.extern.slf4j.Slf4j;

@Component
@Slf4j
public class SocketRelay implements MessageListener {

  static final String CHANNEL = "wtsend:socket:relay";

  /** Written by every instance, so it has to agree byte for byte. */
  private final ObjectMapper json = SocketJson.mapper();

  private final SocketIOServer server;
  private final StringRedisTemplate redis;
  private final InstanceId instanceId;

  public SocketRelay(SocketIOServer server, StringRedisTemplate redis, InstanceId instanceId) {
    this.server = server;
    this.redis = redis;
    this.instanceId = instanceId;
  }

  public void toRoom(String room, String event, Object payload) {
    toRooms(List.of(room), event, payload);
  }

  public void toConversation(ConversationResponse conversation, String event, Object payload) {
    toRooms(conversation.participants().stream()
        .map(ParticipantResponse::userId)
        .map(SocketRooms::user)
        .toList(), event, payload);
  }

  public void toRooms(Collection<String> rooms, String event, Object payload) {
    rooms.forEach(room -> server.getRoomOperations(room).sendEvent(event, payload));
    publish(rooms, event, payload);
  }

  public void toAll(String event, Object payload) {
    server.getBroadcastOperations().sendEvent(event, payload);
    publish(null, event, payload);
  }

  private void publish(Collection<String> rooms, String event, Object payload) {
    try {

      Envelope envelope = new Envelope(instanceId.value(),
          rooms == null ? null : List.copyOf(rooms), event, json.valueToTree(payload));
      redis.convertAndSend(CHANNEL, json.writeValueAsString(envelope));
    } catch (Exception e) {

      log.error("Failed to relay {} to {}", event, rooms, e);
    }
  }

  @Override
  public void onMessage(Message message, byte[] pattern) {
    try {
      Envelope envelope = json.readValue(message.getBody(), Envelope.class);

      if (instanceId.value().equals(envelope.from()))
        return;

      if (envelope.rooms() == null)
        server.getBroadcastOperations().sendEvent(envelope.event(), envelope.payload());
      else
        envelope.rooms().forEach(room -> server.getRoomOperations(room)
            .sendEvent(envelope.event(), envelope.payload()));
    } catch (Exception e) {
      log.error("Failed to apply a relayed socket event", e);
    }
  }

  record Envelope(String from, List<String> rooms, String event, JsonNode payload) {
  }
}
