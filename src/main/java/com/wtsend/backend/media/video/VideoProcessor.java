package com.wtsend.backend.media.video;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.google.common.net.MediaType;
import com.wtsend.backend.common.exception.MediaProcessingException;
import com.wtsend.backend.configs.properties.MediaProperties;
import com.wtsend.backend.media.MediaFailureReason;
import com.wtsend.backend.media.MediaMetadata;
import com.wtsend.backend.media.MediaProcessingResult;
import com.wtsend.backend.media.MediaProcessor;
import com.wtsend.backend.media.ThumbnailGenerator;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class VideoProcessor implements MediaProcessor {

  private static final Set<MediaType> SUPPORTED_TYPES = Set.of(MediaType.MP4_VIDEO);

  private final VideoTool videoTool;
  private final MediaProperties properties;
  private final ThumbnailGenerator thumbnailGenerator;

  @Override
  public Set<MediaType> supportedTypes() {
    return SUPPORTED_TYPES;
  }

  @Override
  public MediaProcessingResult process(Path source) {
    VideoMetadata metadata = videoTool.probe(source);

    validate(metadata);

    BufferedImage frame = videoTool.extractFrame(
        source,
        selectTimestamp(metadata));

    try {
      return MediaProcessingResult.builder()
          .metadata(MediaMetadata.builder()
              .width(metadata.width())
              .height(metadata.height())
              .durationMs(metadata.durationMs())
              .build())
          .thumbnail(thumbnailGenerator.generate(frame))
          .build();

    }

    finally {
      frame.flush();
    }
  }

  private void validate(VideoMetadata metadata) {
    var config = properties.processing().video();

    if (metadata.durationMs() > config.maxDuration().toMillis()) {
      throw new MediaProcessingException(
          MediaFailureReason.VIDEO_TOO_LONG);
    }

    long pixels = (long) metadata.width() * metadata.height();

    if (pixels > config.maxPixels()) {
      throw new MediaProcessingException(
          MediaFailureReason.VIDEO_RESOLUTION_TOO_LARGE);
    }
  }

  private double selectTimestamp(VideoMetadata metadata) {
    return Math.min(
        1.0,
        metadata.durationMs() / 10000.0);
  }
}