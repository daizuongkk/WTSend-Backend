package com.wtsend.backend.services;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.google.common.net.MediaType;
import com.wtsend.backend.common.exception.MediaProcessingException;
import com.wtsend.backend.common.exception.StorageException;
import com.wtsend.backend.common.exception.StorageObjectNotFoundException;
import com.wtsend.backend.configs.properties.MediaProperties;
import com.wtsend.backend.media.*;
import com.wtsend.backend.model.Media;
import com.wtsend.backend.model.enums.MediaStatus;
import com.wtsend.backend.repository.MediaRepository;
import com.wtsend.backend.services.interfaces.IStorageService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class MediaProcessingService {

  private final MediaRepository repo;
  private final IStorageService storageService;
  private final MediaContentValidator contentValidator;
  private final MediaProcessorRegistry processorRegistry;
  private final MediaProperties properties;

  public void process(UUID mediaId) {
    UUID token = UUID.randomUUID();

    if (!claim(mediaId, token)) {
      return;
    }

    Path directory = null;
    Path source = null;

    try {
      Media media = repo.findById(mediaId).orElseThrow();

      MediaType type = MediaType.parse(
          media.getContentType()).withoutParameters();

      MediaProcessor processor = processorRegistry.resolve(type);

      directory = Files.createTempDirectory("wtsend-media-");
      source = directory.resolve("source");

      storageService.downloadObject(
          media.getStorageKey(), source);

      validateSize(media, source);
      contentValidator.validate(source, type);

      MediaProcessingResult result = processor.process(source);

      String thumbnailKey = uploadThumbnail(
          mediaId, token, result.thumbnail());

      finalizeProcessing(
          mediaId, token, result.metadata(), thumbnailKey);

    } catch (MediaProcessingException ex) {
      fail(mediaId, token, ex.getReason());

    } catch (StorageObjectNotFoundException ex) {
      log.error("Storage object missing for media {}", mediaId, ex);
      fail(mediaId, token, MediaFailureReason.STORAGE_OBJECT_NOT_FOUND);

    } catch (StorageException ex) {
      log.error("Storage operation failed for media {}", mediaId, ex);
      fail(mediaId, token, MediaFailureReason.STORAGE_ERROR);

    } catch (Exception ex) {
      log.error("Media processing failed: {}", mediaId, ex);
      fail(mediaId, token, MediaFailureReason.PROCESS_ERROR);

    } finally {
      deleteTemporaryFile(source);
      deleteTemporaryFile(directory);
    }
  }

  private boolean claim(UUID mediaId, UUID token) {
    Instant now = Instant.now();

    return repo.claimProcessing(
        mediaId,
        MediaStatus.PROCESSING,
        token,
        now,
        now.plus(properties.processing().leaseDuration())) == 1;
  }

  private void validateSize(Media media, Path source)
      throws IOException {

    if (Files.size(source) != media.getSizeBytes()) {
      throw new MediaProcessingException(
          MediaFailureReason.CONTENT_MISMATCH);
    }
  }

  private String uploadThumbnail(
      UUID mediaId,
      UUID token,
      MediaThumbnail thumbnail) {

    if (thumbnail == null) {
      return null;
    }

    String key = "thumb/%s/%s.%s".formatted(
        mediaId,
        token,
        thumbnail.extension());

    storageService.putObject(
        key,
        thumbnail.content(),
        thumbnail.contentType().toString());

    return key;
  }

  private void finalizeProcessing(
      UUID mediaId,
      UUID token,
      MediaMetadata metadata,
      String thumbnailKey) {

    int updated = repo.markReady(
        mediaId,
        token,
        MediaStatus.PROCESSING,
        MediaStatus.READY,
        metadata.width(),
        metadata.height(),
        metadata.durationMs(),
        metadata.pageCount(),
        thumbnailKey,
        Instant.now());

    if (updated == 0) {
      log.warn("Processing ownership lost for media {}", mediaId);
      return;
    }

    log.debug("Media {} processed successfully", mediaId);
  }

  private void fail(
      UUID mediaId,
      UUID token,
      MediaFailureReason reason) {

    int updated = repo.markFailed(
        mediaId,
        token,
        MediaStatus.PROCESSING,
        MediaStatus.FAILED,
        reason.name(),
        Instant.now());

    if (updated == 1) {
      log.warn("Media {} processing failed: {}", mediaId, reason);
    }
  }

  private void deleteTemporaryFile(Path path) {
    if (path == null) {
      return;
    }

    try {
      Files.deleteIfExists(path);
    } catch (IOException ex) {
      log.warn("Could not delete temporary media file", ex);
    }
  }
}