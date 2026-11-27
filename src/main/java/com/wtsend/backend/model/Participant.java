package com.wtsend.backend.model;

import java.io.Serializable;
import java.time.Instant;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.experimental.FieldDefaults;

@Getter
@Setter
@Table(name = "participants", uniqueConstraints = @UniqueConstraint(columnNames = { "conversationId", "userId" }))
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EntityListeners(AuditingEntityListener.class)
@FieldDefaults(level = AccessLevel.PRIVATE)
public class Participant implements Serializable {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  Long id;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "conversationId", unique = true)
  private Conversation conversation;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "userId", unique = true)
  User user;

  Instant lastReadAt;

  /**
   * Never null, and the default is load-bearing: the increment is SQL
   * arithmetic, so a NULL here would make every later increment a no-op and
   * kill this conversation's unread badge for good. V5 backfilled the existing
   * rows and made the column NOT NULL DEFAULT 0.
   */
  @Column(nullable = false)
  @Builder.Default
  Long unreadCounts = 0L;

  Instant joinedAt;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "lastSeenMessageId")
  Message lastSeenMessage;

  @Column(name = "createdAt")
  @CreatedDate
  Instant createdAt;

  @Column(name = "updatedAt")
  @LastModifiedDate
  Instant updatedAt;
}
