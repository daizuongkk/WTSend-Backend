package com.wtsend.backend.media;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;

import javax.imageio.ImageIO;
import javax.imageio.stream.ImageInputStream;

import org.springframework.stereotype.Component;

import com.google.common.net.MediaType;
import com.wtsend.backend.common.exception.MediaProcessingException;
import com.wtsend.backend.configs.properties.MediaProperties;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class ImageProcessor implements MediaProcessor {

  private static final Set<MediaType> SUPPORTED_TYPES = Set.of(
      MediaType.JPEG,
      MediaType.PNG,
      MediaType.WEBP);

  private final MediaProperties properties;
  private final ThumbnailGenerator thumbnailGenerator;

  @Override
  public Set<MediaType> supportedTypes() {
    return SUPPORTED_TYPES;
  }

  @Override
  public MediaProcessingResult process(Path source) {
    BufferedImage image = decode(source);

    try {
      return MediaProcessingResult.builder()
          .metadata(MediaMetadata.builder()
              .width(image.getWidth())
              .height(image.getHeight())
              .build())
          .thumbnail(thumbnailGenerator.generate(image))
          .build();

    } finally {
      image.flush();
    }
  }

  private BufferedImage decode(Path source) {
    try (var input = ImageIO.createImageInputStream(source.toFile())) {

      if (input == null) {
        throw new MediaProcessingException(
            MediaFailureReason.PROCESS_ERROR);
      }

      return readImage(input);

    } catch (IOException ex) {
      throw new MediaProcessingException(
          MediaFailureReason.INVALID_IMAGE, ex);
    }
  }

  private BufferedImage readImage(ImageInputStream input)
      throws IOException {

    var readers = ImageIO.getImageReaders(input);

    if (!readers.hasNext()) {
      throw new MediaProcessingException(
          MediaFailureReason.UNSUPPORTED_IMAGE_FORMAT);
    }

    var reader = readers.next();

    try {
      reader.setInput(input, true, true);

      validateDimensions(
          reader.getWidth(0),
          reader.getHeight(0));

      BufferedImage image = reader.read(0);

      if (image == null) {
        throw new MediaProcessingException(
            MediaFailureReason.INVALID_IMAGE);
      }

      return image;

    } finally {
      reader.dispose();
    }
  }

  private void validateDimensions(int width, int height) {
    if (width <= 0 || height <= 0) {
      throw new MediaProcessingException(
          MediaFailureReason.INVALID_IMAGE);
    }

    long pixels = (long) width * height;

    if (pixels > properties.processing().maxImagePixels()) {
      throw new MediaProcessingException(
          MediaFailureReason.IMAGE_TOO_LARGE);
    }
  }
}