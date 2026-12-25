package com.wtsend.backend.media;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import org.springframework.stereotype.Component;

import com.google.common.net.MediaType;
import com.wtsend.backend.common.exception.MediaProcessingException;
import com.wtsend.backend.configs.properties.MediaProperties;

import lombok.RequiredArgsConstructor;
import net.coobird.thumbnailator.Thumbnails;

@Component
@RequiredArgsConstructor
public class ThumbnailGenerator {

  private static final String FORMAT = "jpg";

  private final MediaProperties properties;

  public MediaThumbnail generate(BufferedImage source) {
    var config = properties.processing().thumbnail();

    BufferedImage resized = source;
    BufferedImage rgb = source;

    try {
      resized = resize(source, config.maxSize());
      rgb = toRgb(resized);

      return new MediaThumbnail(
          encode(rgb, config.quality()),
          MediaType.JPEG,
          FORMAT);

    } catch (IOException ex) {
      throw new MediaProcessingException(
          MediaFailureReason.THUMBNAIL_GENERATION_FAILED,
          ex);

    } finally {
      if (rgb != source && rgb != resized) {
        rgb.flush();
      }

      if (resized != source) {
        resized.flush();
      }
    }
  }

  private BufferedImage resize(
      BufferedImage source,
      int maxSize) throws IOException {

    int longestSide = Math.max(
        source.getWidth(),
        source.getHeight());

    if (longestSide <= maxSize) {
      return source;
    }

    return Thumbnails.of(source)
        .size(maxSize, maxSize)
        .asBufferedImage();
  }

  private BufferedImage toRgb(BufferedImage source) {
    if (source.getType() == BufferedImage.TYPE_INT_RGB) {
      return source;
    }

    BufferedImage rgb = new BufferedImage(
        source.getWidth(),
        source.getHeight(),
        BufferedImage.TYPE_INT_RGB);

    var graphics = rgb.createGraphics();

    try {
      graphics.setColor(Color.WHITE);
      graphics.fillRect(
          0, 0, rgb.getWidth(), rgb.getHeight());

      graphics.drawImage(source, 0, 0, null);

      return rgb;

    } finally {
      graphics.dispose();
    }
  }

  private byte[] encode(
      BufferedImage source,
      double quality) throws IOException {

    var output = new ByteArrayOutputStream();

    Thumbnails.of(source)
        .scale(1.0)
        .outputFormat(FORMAT)
        .outputQuality(quality)
        .toOutputStream(output);

    return output.toByteArray();
  }
}