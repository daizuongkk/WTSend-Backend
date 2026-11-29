package com.wtsend.backend.services;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import com.google.common.net.HttpHeaders;
import com.google.common.net.MediaType;
import com.wtsend.backend.common.exception.AppException;
import com.wtsend.backend.common.exception.ErrorCode;
import com.wtsend.backend.dto.request.InitUploadRequest;
import com.wtsend.backend.dto.response.InitUploadResponse;
import com.wtsend.backend.dto.response.MediaResponse;
import com.wtsend.backend.event.MediaUploadedEvent;
import com.wtsend.backend.model.Media;
import com.wtsend.backend.model.enums.MediaStatus;
import com.wtsend.backend.repository.MediaRepository;
import com.wtsend.backend.services.interfaces.IMediaService;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectResponse;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

@Service
@RequiredArgsConstructor
public class MediaService implements IMediaService {
  private final S3Presigner presigner;
  private final S3Client s3;
  private final MediaRepository repo;
  private final ApplicationEventPublisher events;

  @Value("${aws.s3.bucket-name}")
  private String bucket;

  private static final Duration PUT_TTL = Duration.ofMinutes(10);
  private static final Duration GET_TTL = Duration.ofMinutes(10);
  private static final long MB = 1024L * 1024;

  private static final Map<MediaType, String> EXT = Map.of(
      MediaType.create("image", "jpg"), ".jpg",
      MediaType.JPEG, ".jpeg",
      MediaType.PNG, ".png",
      MediaType.WEBP, ".webp",
      MediaType.MP4_VIDEO, ".mp4",
      MediaType.PDF, ".pdf");

  private long maxSizeFor(MediaType t) {
    if (t.is(Objects.requireNonNull(MediaType.ANY_IMAGE_TYPE)))
      return 10 * MB;
    if (t.is(Objects.requireNonNull(MediaType.ANY_VIDEO_TYPE)))
      return 100 * MB;
    return 20 * MB;
  }

  @Override
  public Media getSendable(String userId, UUID mediaId) {
    Media m = repo.findById(mediaId)
        .orElseThrow(() -> new AppException(ErrorCode.MEDIA_NOT_FOUND).withDetail("id=" + mediaId));

    if (!m.getOwnerId().equals(userId))
      throw new AppException(ErrorCode.NOT_MEDIA_OWNER);

    if (m.getStatus() != MediaStatus.READY)
      throw new AppException(ErrorCode.MEDIA_NOT_READY);

    return m;
  }

  @SuppressWarnings("null")
  public InitUploadResponse initUpload(String userId, InitUploadRequest req) {
    MediaType contentType = MediaType.parse(req.contentType());
    if (!EXT.containsKey(contentType)
        || req.size() > maxSizeFor(contentType))
      throw new AppException(ErrorCode.INVALID_REQUEST);

    UUID id = UUID.randomUUID();
    String key = "media/%s/%s%s".formatted(LocalDate.now(ZoneId.systemDefault()), id, EXT.get(contentType));
    repo.save(Media.pending(id, userId, req, key));

    String url = presigner.presignPutObject(r -> r
        .signatureDuration(PUT_TTL)
        .putObjectRequest(p -> p
            .bucket(bucket)
            .key(key)
            .contentType(req.contentType())
            .contentLength(req.size())))
        .url()
        .toString();

    return new InitUploadResponse(id, url, "PUT",
        Map.of(HttpHeaders.CONTENT_TYPE, req.contentType()),
        Instant.now().plus(PUT_TTL));
  }

  @Override
  @Transactional
  public MediaResponse completeUpload(String userId, UUID id) {
    Media m = repo.findByIdAndOwnerId(id, userId).orElseThrow(() -> new AppException(ErrorCode.MEDIA_NOT_FOUND));
    if (m.getStatus() != MediaStatus.PENDING)
      return toResponse(m);

    HeadObjectResponse head;
    try {
      head = s3.headObject(b -> b.bucket(bucket).key(m.getStorageKey()));
    } catch (NoSuchKeyException e) {
      throw new AppException(ErrorCode.MEDIA_NOT_FOUND);
    } catch (S3Exception e) {
      throw new AppException(ErrorCode.FILE_UPLOAD_FAILED);
    }

    if (head.contentLength() != m.getSizeBytes().longValue())
      throw new AppException(ErrorCode.MEDIA_SIZE_MISMACTH);

    m.setStatus(MediaStatus.PROCESSING);
    m.setUpdatedAt(Instant.now());
    events.publishEvent(new MediaUploadedEvent(m.getId()));
    return toResponse(m);
  }

  public MediaResponse get(String userId, UUID id) {
    Media m = repo.findById(id).orElseThrow(() -> new AppException(ErrorCode.MEDIA_NOT_FOUND));
    if (!m.getOwnerId().equals(userId))
      throw new AppException(ErrorCode.NOT_MEDIA_OWNER);
    return toResponse(m);
  }

  public MediaResponse toResponse(Media m) {
    String thumb = m.getThumbnailKey() == null ? null : presignGet(m.getThumbnailKey());
    return new MediaResponse(m.getId(), m.getOriginalName(), m.getContentType(),
        m.getSizeBytes(), m.getStatus(), m.getWidth(), m.getHeight(),
        m.getDurationSec(), thumb);
  }

  public String presignGet(String key) {
    return presigner.presignGetObject(r -> r
        .signatureDuration(GET_TTL)
        .getObjectRequest(g -> g
            .bucket(bucket)
            .key(key)
            .build()))
        .url()
        .toString();
  }
}
