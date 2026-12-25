package com.wtsend.backend.media;

import java.io.IOException;
import java.nio.file.Path;

import org.apache.tika.Tika;
import org.springframework.stereotype.Component;

import com.google.common.net.MediaType;
import com.wtsend.backend.common.exception.MediaProcessingException;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class MediaContentValidator {

  private final Tika tika;

  public void validate(
      Path source,
      MediaType expectedType) throws IOException {

    MediaType detectedType = MediaType
        .parse(tika.detect(source))
        .withoutParameters();

    if (!expectedType.withoutParameters().equals(detectedType)) {
      throw new MediaProcessingException(
          MediaFailureReason.CONTENT_MISMATCH);
    }
  }
}