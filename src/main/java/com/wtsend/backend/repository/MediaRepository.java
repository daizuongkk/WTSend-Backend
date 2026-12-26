package com.wtsend.backend.repository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.wtsend.backend.model.Media;
import com.wtsend.backend.model.enums.MediaStatus;

import jakarta.persistence.LockModeType;
import jakarta.transaction.Transactional;

public interface MediaRepository extends JpaRepository<Media, UUID> {

  Optional<Media> findByIdAndOwnerId(UUID id, String userId);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Query("""
      UPDATE Media m
      SET m.status = :nextStatus,
          m.updatedAt = :updatedAt
      WHERE m.id = :id
        AND m.status = :expectedStatus
      """)
  int transitionStatus(
      @Param("id") UUID id,
      @Param("expectedStatus") MediaStatus expectedStatus,
      @Param("nextStatus") MediaStatus nextStatus,
      @Param("updatedAt") Instant updatedAt);

  Optional<Media> findByOwnerIdAndClientId(String userId, UUID clientMediaId);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Transactional
  @Query("""
      UPDATE Media m
      SET m.processingToken = :token,
          m.processingLeaseUntil = :leaseUntil,
          m.processingAttempts = m.processingAttempts + 1,
          m.updatedAt = :now
      WHERE m.id = :id
        AND m.status = :status
        AND (
          m.processingLeaseUntil IS NULL
          OR m.processingLeaseUntil <= :now
        )
      """)
  int claimProcessing(
      UUID id,
      MediaStatus status,
      UUID token,
      Instant now,
      Instant leaseUntil);

  @Transactional
  @Modifying
  @Query("""
      UPDATE Media m
      SET m.status = :readyStatus,
          m.width = :width,
          m.height = :height,
          m.durationMs = :durationMs,
          m.pageCount = :pageCount,
          m.thumbnailKey = :thumbnailKey,
          m.failReason = NULL,
          m.processingToken = NULL,
          m.processingLeaseUntil = NULL,
          m.updatedAt = :now
      WHERE m.id = :id
        AND m.status = :processingStatus
        AND m.processingToken = :token
        AND m.processingLeaseUntil > :now
      """)
  int markReady(
      UUID id,
      UUID token,
      MediaStatus processingStatus,
      MediaStatus readyStatus,
      Integer width,
      Integer height,
      Long durationMs,
      Integer pageCount,
      String thumbnailKey,
      Instant now);

  @Modifying(clearAutomatically = true, flushAutomatically = true)
  @Transactional
  @Query("""
      UPDATE Media m
      SET m.status = :failedStatus,
          m.failReason = :reason,
          m.processingToken = NULL,
          m.processingLeaseUntil = NULL,
          m.updatedAt = :now
      WHERE m.id = :id
        AND m.status = :processingStatus
        AND m.processingToken = :token
        AND m.processingLeaseUntil > :now
      """)
  int markFailed(
      UUID id,
      UUID token,
      MediaStatus processingStatus,
      MediaStatus failedStatus,
      String reason,
      Instant now);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("""
      SELECT m
      FROM Media m
      WHERE m.id = :id
      """)
  Optional<Media> findByIdForUpdate(UUID id);
}
