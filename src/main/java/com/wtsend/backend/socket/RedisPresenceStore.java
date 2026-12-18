package com.wtsend.backend.socket;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class RedisPresenceStore {

  /** A user whose heartbeat is older than this is not reported online. */
  static final Duration ONLINE_TTL = Duration.ofSeconds(90);

  /**
   * Socket sets outlive their heartbeat window so a brief Redis or scheduler
   * hiccup does not drop a live socket's entry, but still expire on their own
   * if the instance holding them dies.
   */
  private static final Duration SOCKETS_TTL = Duration.ofSeconds(180);

  private static final String ONLINE_KEY = "presence:online";
  private static final String SOCKETS_KEY_PREFIX = "presence:sockets:";

  private static final RedisScript<Long> ADD = new DefaultRedisScript<>("""
      local score = redis.call('ZSCORE', KEYS[2], ARGV[4])
      local wasOnline = score and tonumber(score) >= tonumber(ARGV[6])
      redis.call('SADD', KEYS[1], ARGV[1])
      redis.call('EXPIRE', KEYS[1], ARGV[3])
      if ARGV[5] == '1' then
        redis.call('ZADD', KEYS[2], ARGV[2], ARGV[4])
      end
      if wasOnline then
        return 0
      end
      return 1
      """, Long.class);

  @SuppressWarnings("rawtypes")
  private static final RedisScript<List> PRUNE = new DefaultRedisScript<>("""
      local stale = redis.call('ZRANGEBYSCORE', KEYS[1], '-inf', ARGV[1])
      redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', ARGV[1])
      return stale
      """, List.class);

  private static final RedisScript<Long> REMOVE = new DefaultRedisScript<>("""
      redis.call('SREM', KEYS[1], ARGV[1])
      if redis.call('SCARD', KEYS[1]) == 0 then
        redis.call('DEL', KEYS[1])
        redis.call('ZREM', KEYS[2], ARGV[2])
        return 1
      end
      return 0
      """, Long.class);

  private static final RedisScript<Long> TOUCH = new DefaultRedisScript<>("""
      redis.call('EXPIRE', KEYS[1], ARGV[2])
      if ARGV[4] == '1' then
        redis.call('ZADD', KEYS[2], ARGV[1], ARGV[3])
      else
        redis.call('ZADD', KEYS[2], 'XX', ARGV[1], ARGV[3])
      end
      return 1
      """, Long.class);

  /**
   * KEYS: sockets, online. ARGV: now, userId. Returns 1 if the user is now
   * listed.
   */
  private static final RedisScript<Long> SHOW = new DefaultRedisScript<>("""
      if redis.call('SCARD', KEYS[1]) == 0 then
        return 0
      end
      redis.call('ZADD', KEYS[2], ARGV[1], ARGV[2])
      return 1
      """, Long.class);

  private final StringRedisTemplate redis;
  private final InstanceId instanceId;

  public boolean add(String userId, UUID socketId, boolean visible) {
    Long cameOnline = redis.execute(ADD, keys(userId),
        member(socketId), now(), ttlSeconds(SOCKETS_TTL), userId,
        visible ? "1" : "0", staleBefore());
    return cameOnline != null && cameOnline == 1L;
  }

  public void hide(String userId) {
    redis.opsForZSet().remove(ONLINE_KEY, userId);
  }

  public boolean show(String userId) {
    Long listed = redis.execute(SHOW, keys(userId), now(), userId);
    return listed != null && listed == 1L;
  }

  public boolean remove(String userId, UUID socketId) {
    Long wentOffline = redis.execute(REMOVE, keys(userId), member(socketId), userId);
    return wentOffline != null && wentOffline == 1L;
  }

  public void touch(String userId, boolean visible) {
    redis.execute(TOUCH, keys(userId), now(), ttlSeconds(SOCKETS_TTL), userId,
        visible ? "1" : "0");
  }

  public Set<String> onlineUserIds() {
    Set<String> ids = redis.opsForZSet().rangeByScore(ONLINE_KEY,
        Instant.now().minus(ONLINE_TTL).getEpochSecond(), Double.POSITIVE_INFINITY);
    return ids == null ? Set.of() : ids;
  }

  @SuppressWarnings("unchecked")
  List<String> pruneStale() {
    List<String> removed = redis.execute(PRUNE, List.of(ONLINE_KEY), staleBefore());
    return removed == null ? List.of() : removed;
  }

  private List<String> keys(String userId) {
    return List.of(SOCKETS_KEY_PREFIX + userId, ONLINE_KEY);
  }

  private String member(UUID socketId) {
    return instanceId.value() + ":" + socketId;
  }

  private String now() {
    return String.valueOf(Instant.now().getEpochSecond());
  }

  private String staleBefore() {
    return String.valueOf(Instant.now().minus(ONLINE_TTL).getEpochSecond());
  }

  private String ttlSeconds(Duration duration) {
    return String.valueOf(duration.toSeconds());
  }
}
