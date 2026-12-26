package com.wtsend.backend.services;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.google.common.net.MediaType;
import com.wtsend.backend.common.exception.AppException;
import com.wtsend.backend.common.exception.ErrorCode;
import com.wtsend.backend.configs.properties.MediaProperties;
import com.wtsend.backend.dto.ObjectMetadata;
import com.wtsend.backend.dto.PresignedUrl;
import com.wtsend.backend.dto.request.InitUploadRequest;
import com.wtsend.backend.dto.response.InitUploadResponse;
import com.wtsend.backend.dto.response.MediaResponse;
import com.wtsend.backend.event.MediaUploadedEvent;
import com.wtsend.backend.libs.mapper.MediaMapper;
import com.wtsend.backend.model.Media;
import com.wtsend.backend.model.enums.MediaStatus;
import com.wtsend.backend.repository.MediaRepository;
import com.wtsend.backend.services.interfaces.IMediaService;
import com.wtsend.backend.services.interfaces.IStorageService;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class MediaService implements IMediaService {

  private final MediaProperties mediaProperties;

  private static final Map<MediaType, String> EXT = Map.of(
      MediaType.create("image", "jpg"), ".jpg",
      MediaType.JPEG, ".jpeg",
      MediaType.PNG, ".png",
      MediaType.WEBP, ".webp",
      MediaType.MP4_VIDEO, ".mp4",
      MediaType.PDF, ".pdf");

  private final IStorageService storageService;
  private final MediaRepository repo;
  private final ApplicationEventPublisher events;
  private final MediaMapper mediaMapper;

  @Override
  @Transactional
  public InitUploadResponse initUpload(
      String userId,
      InitUploadRequest req) {
    MediaType contentType = validateUploadRequest(req);

    Media media = repo
        .findByOwnerIdAndClientId(
            userId,
            req.clientMediaId())
        .orElseGet(() -> createPendingMedia(userId, req, contentType));

    if (!Objects.equals(
        media.getContentType(), req.contentType())
        || media.getSizeBytes() != req.size()) {
      throw new AppException(ErrorCode.INVALID_REQUEST);
    }

    if (media.getStatus() != MediaStatus.PENDING) {
      throw new AppException(
          ErrorCode.INVALID_REQUEST);
    }

    PresignedUrl presigned = storageService.presignPut(
        media.getStorageKey(),
        req.contentType(),
        req.size(),
        mediaProperties.upload().ttl());

    return new InitUploadResponse(
        media.getId(),
        presigned.url(),
        presigned.method(),
        presigned.headers(),
        presigned.expiresAt());
  }

  @Override
  @Transactional
  public MediaResponse completeUpload(String userId, UUID id) {

    Media media = findOwnedMedia(userId, id);

    if (media.getStatus() != MediaStatus.PENDING) {
      return mediaMapper.toResponse(media);
    }

    ObjectMetadata metadata = storageService.headObject(media.getStorageKey());

    if (metadata.contentLength() != media.getSizeBytes()) {
      throw new AppException(
          ErrorCode.MEDIA_SIZE_MISMATCH);
    }

    int updated = repo.transitionStatus(
        media.getId(),
        MediaStatus.PENDING,
        MediaStatus.PROCESSING,
        Instant.now());

    if (updated == 1) {
      events.publishEvent(
          new MediaUploadedEvent(media.getId()));
    }
    return mediaMapper.toResponse(media);
  }

  @Override
  public PresignedUrl presignDownload(Media media) {
    ensureReady(media);

    return storageService.presignGet(
        media.getStorageKey(),
        mediaProperties.download().ttl());
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public Media getSendableForUpdate(
      String userId,
      UUID mediaId) {

    Media media = repo.findByIdForUpdate(mediaId)
        .orElseThrow(() -> new AppException(
            ErrorCode.MEDIA_NOT_FOUND));

    if (!media.getOwnerId().equals(userId)) {
      throw new AppException(ErrorCode.NOT_MEDIA_OWNER);
    }

    if (media.getStatus() != MediaStatus.READY) {
      throw new AppException(ErrorCode.MEDIA_NOT_READY);
    }

    return media;
  }

  @Override
  public Media getSendable(
      String userId,
      UUID mediaId) {
    Media media = findOwnedMedia(userId, mediaId);

    ensureReady(media);

    return media;
  }

  @Override
  public MediaResponse get(
      String userId,
      UUID id) {
    return mediaMapper.toResponse(
        findOwnedMedia(userId, id));
  }

  private Media findOwnedMedia(
      String userId,
      UUID mediaId) {
    return repo.findByIdAndOwnerId(mediaId, userId)
        .orElseThrow(() -> new AppException(ErrorCode.MEDIA_NOT_FOUND));
  }

  private void ensureReady(Media media) {
    if (media.getStatus() != MediaStatus.READY) {
      throw new AppException(ErrorCode.MEDIA_NOT_READY);
    }
  }

  private Media createPendingMedia(
      String userId,
      InitUploadRequest req,
      MediaType contentType) {
    UUID id = UUID.randomUUID();

    String key = "media/%s/%s%s".formatted(
        LocalDate.now(ZoneOffset.UTC),
        id,
        EXT.get(contentType));

    return repo.save(
        Media.pending(id, userId, req, key));
  }

  @SuppressWarnings("null")
  private MediaType validateUploadRequest(
      InitUploadRequest req) {
    MediaType contentType;

    contentType = MediaType.parse(req.contentType());

    if (!EXT.containsKey(contentType)
        || req.size() <= 0
        || req.size() > maxSizeFor(contentType)) {
      throw new AppException(ErrorCode.INVALID_REQUEST);
    }

    return contentType;
  }

  @SuppressWarnings("null")
  private long maxSizeFor(MediaType type) {
    var upload = mediaProperties.upload();

    if (type.is(MediaType.ANY_IMAGE_TYPE)) {
      return upload.maxImageSize().toBytes();
    }

    if (type.is(MediaType.ANY_VIDEO_TYPE)) {
      return upload.maxVideoSize().toBytes();
    }

    return upload.maxDocumentSize().toBytes();
  }
}