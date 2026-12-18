package com.wtsend.backend.socket;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.wtsend.backend.repository.UserRepository;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class PresenceAnnouncer {

  private final SocketRelay relay;
  private final UserRepository userRepository;
  private final RedisPresenceStore presence;

  /** Looks the audience up. For callers with no socket to read it from. */
  public void announce(String userId, boolean online) {
    announce(userId, audienceFor(userId), online);
  }

  /** With an audience already in hand, such as one just queried by the caller. */
  public void announce(String userId, List<String> audience, boolean online) {
    if (audience.isEmpty())
      return;

    relay.toRooms(audience.stream().map(SocketRooms::user).toList(),
        "presence-changed", new PresenceChange(userId, online));
  }

  public void announceAmong(Collection<String> userIds) {
    Set<String> linked = new LinkedHashSet<>(userIds);
    if (linked.size() < 2)
      return;

    Set<String> online = presence.onlineUserIds();
    for (String subject : linked) {
      for (String other : linked) {
        if (!other.equals(subject) && online.contains(other))
          announce(other, List.of(subject), true);
      }
    }
  }

  public List<String> audienceFor(String userId) {
    return userRepository.findIdsAllowedToSeePresenceOf(userId);
  }
}
