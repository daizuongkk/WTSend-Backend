package com.wtsend.backend.socket;

public final class SocketRooms {
  private SocketRooms() {
  }

  public static String conversation(Long conversationId) {
    return "conversation:" + conversationId;
  }

  public static String user(String userId) {
    return "user:" + userId;
  }
}
