package com.wtsend.backend.model;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import com.wtsend.backend.dto.MessageType;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@EntityListeners(AuditingEntityListener.class)
@Table(name = "messages", uniqueConstraints = {
    @UniqueConstraint(name = "uk_messages_conv_sender_client_msg", columnNames = { "conversation_id", "sender_id",
        "client_message_id" })
})
public class Message implements Serializable {
  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  @OneToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "media_id", unique = true)
  private Media media;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "senderId")
  private User sender;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "conversationId")
  private Conversation conversation;

  @Column(nullable = false)
  private UUID clientMessageId;

  @Column(columnDefinition = "TEXT")
  private String content;

  private MessageType type;

  @Column(name = "createdAt")
  @CreatedDate
  private Instant createdAt;

  @Column(name = "updatedAt")
  @LastModifiedDate
  private Instant updatedAt;
}
