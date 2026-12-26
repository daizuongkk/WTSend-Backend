package com.wtsend.backend.repository;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.wtsend.backend.model.Message;
import com.wtsend.backend.model.Participant;

public interface ParticipantRepository extends JpaRepository<Participant, Long> {

  boolean existsByConversationIdAndUserId(Long conversationId, String userId);

  Optional<Participant> findByConversationIdAndUserId(Long id, String userId);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("UPDATE Participant p SET p.unreadCounts = COALESCE(p.unreadCounts, 0) + 1 " +
      "WHERE p.conversation.id = :convId AND p.user.id <> :senderId")
  void incrementUnreadCountsForOthers(@Param("convId") Long convId, @Param("senderId") String senderId);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("UPDATE Participant p SET p.unreadCounts = 0 " +
      "WHERE p.conversation.id = :convId AND p.user.id = :senderId")
  void resetUnreadCountForSender(@Param("convId") Long convId, @Param("senderId") String senderId);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("""
          UPDATE Participant p
             SET p.unreadCounts = 0,
                 p.lastSeenMessage = :lastSeen,
                 p.lastReadAt = :readAt
           WHERE p.conversation.id = :convId
             AND p.user.id = :userId
      """)
  int markSeen(@Param("convId") Long convId, @Param("userId") String userId,
      @Param("lastSeen") Message lastSeen, @Param("readAt") Instant readAt);
}
