package com.wtsend.backend.model;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import com.wtsend.backend.dto.request.InitUploadRequest;
import com.wtsend.backend.media.MediaFailureReason;
import com.wtsend.backend.model.enums.MediaStatus;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Builder
@Getter
@Setter
@EntityListeners(AuditingEntityListener.class)
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "media", uniqueConstraints = {
    @UniqueConstraint(name = "uk_media_owner_client_id", columnNames = {
        "owner_id",
        "client_id"
    })
})
public class Media {
  @Id
  private UUID id;
  private UUID clientId;
  private String ownerId;
  private String originalName;
  private String mediaType;
  private String contentType;
  private Long sizeBytes;
  private String storageKey;
  private String thumbnailKey;
  @Enumerated(EnumType.STRING)
  private MediaStatus status;
  private Integer durationSec;
  @Enumerated(EnumType.STRING)
  @Column(length = 64)
  private MediaFailureReason failReason;

  private Integer width;

  private Integer height;

  private Long durationMs;

  private Integer pageCount;

  private UUID processingToken;
  private Instant processingLeaseUntil;
  private int processingAttempts;
  @CreatedDate
  @Column(updatable = false)
  private Instant createdAt;

  @LastModifiedDate
  private Instant updatedAt;

  public static Media pending(UUID id, String ownerId, InitUploadRequest req, String key) {
    Media m = new Media();
    m.id = id;
    m.ownerId = ownerId;
    m.originalName = req.fileName();
    m.contentType = req.contentType();
    m.sizeBytes = req.size();
    m.storageKey = key;
    m.status = MediaStatus.PENDING;
    return m;
  }

}
