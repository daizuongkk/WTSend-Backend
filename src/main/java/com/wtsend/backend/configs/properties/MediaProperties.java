package com.wtsend.backend.configs.properties;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

@Validated
@ConfigurationProperties(prefix = "media")
public record MediaProperties(

    @Valid @NotNull Upload upload,

    @Valid @NotNull Download download,

    @Valid @NotNull Processing processing

) {

  public record Upload(
      @NotNull Duration ttl,
      @NotNull DataSize maxImageSize,
      @NotNull DataSize maxVideoSize,
      @NotNull DataSize maxDocumentSize) {

    public Upload {
      requirePositive(ttl, "media.upload.ttl");
      requirePositive(maxImageSize, "media.upload.max-image-size");
      requirePositive(maxVideoSize, "media.upload.max-video-size");
      requirePositive(maxDocumentSize, "media.upload.max-document-size");
    }
  }

  public record Download(@NotNull Duration ttl) {

    public Download {
      requirePositive(ttl, "media.download.ttl");
    }
  }

  private static void requirePositive(
      Duration value,
      String property) {

    if (value == null || value.isNegative() || value.isZero()) {
      throw new IllegalArgumentException(
          property + " must be positive");
    }
  }

  private static void requirePositive(
      DataSize value,
      String property) {

    if (value == null || value.toBytes() <= 0) {
      throw new IllegalArgumentException(
          property + " must be positive");
    }
  }

  public record Processing(
      @NotNull Duration leaseDuration,
      @Positive long maxImagePixels,
      @Valid @NotNull Thumbnail thumbnail,
      @Valid @NotNull Video video,
      @Valid @NotNull Pdf pdf) {
  }

  public record Thumbnail(
      @Positive int maxSize,

      @DecimalMin(value = "0.0", inclusive = false) @DecimalMax("1.0") double quality) {
  }

  public record Video(
      @NotBlank String ffmpegPath,
      @NotBlank String ffprobePath,
      @NotNull Duration maxDuration,
      @Positive long maxPixels,
      @NotNull Duration probeTimeout,
      @NotNull Duration thumbnailTimeout) {

    public Video {
      requirePositive(maxDuration, "maxDuration");
      requirePositive(probeTimeout, "probeTimeout");
      requirePositive(thumbnailTimeout, "thumbnailTimeout");
    }

    private static void requirePositive(
        Duration value, String name) {

      if (value == null || value.isZero() || value.isNegative()) {
        throw new IllegalArgumentException(
            name + " must be positive");
      }
    }
  }

  public record Pdf(
      @Positive int maxPages) {
  }
}