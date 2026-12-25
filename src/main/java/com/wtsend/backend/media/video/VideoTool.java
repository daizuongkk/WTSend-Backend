package com.wtsend.backend.media.video;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.springframework.stereotype.Component;

import com.wtsend.backend.common.exception.MediaProcessingException;
import com.wtsend.backend.configs.properties.MediaProperties;
import com.wtsend.backend.media.MediaFailureReason;

import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public class VideoTool {

  private static final int MAX_PROBE_OUTPUT = 256 * 1024;
  private static final int MAX_FRAME_OUTPUT = 32 * 1024 * 1024;
  private final FFmpegProcessRunner runner;
  private final ObjectMapper objectMapper;
  private final MediaProperties properties;

  public VideoMetadata probe(Path source) {
    var config = properties.processing().video();

    List<String> command = List.of(
        config.ffprobePath(),

        "-v", "error",

        "-protocol_whitelist", "file",
        "-select_streams", "V:0",

        "-show_entries",
        "stream=codec_name,width,height,duration"
            + ":stream_side_data=rotation"
            + ":format=duration,format_name",

        "-of", "json",

        "-i", source.toAbsolutePath().toString());

    byte[] output = runner.execute(
        command,
        config.probeTimeout(),
        MAX_PROBE_OUTPUT);

    FFprobeResult result = parseProbeResult(output);

    return toMetadata(result);
  }

  public BufferedImage extractFrame(
      Path source,
      double timestampSeconds) {

    if (!Double.isFinite(timestampSeconds)
        || timestampSeconds < 0) {
      throw new IllegalArgumentException(
          "Invalid frame timestamp");
    }

    var config = properties.processing().video();

    String timestamp = String.format(
        Locale.ROOT,
        "%.6f",
        timestampSeconds);

    List<String> command = List.of(
        config.ffmpegPath(),

        "-nostdin",
        "-hide_banner",
        "-v", "error",

        "-protocol_whitelist", "file",

        "-ss", timestamp,
        "-threads", "1",
        "-i", source.toAbsolutePath().toString(),

        "-map", "0:V:0",
        "-an",
        "-sn",
        "-dn",

        "-frames:v", "1",

        "-c:v", "png",
        "-threads", "1",

        "-f", "image2pipe",
        "pipe:1");

    byte[] output = runner.execute(
        command,
        config.thumbnailTimeout(),
        MAX_FRAME_OUTPUT);

    return decodeFrame(output);
  }

  private BufferedImage decodeFrame(byte[] content) {
    try (var input = new ByteArrayInputStream(content)) {

      BufferedImage frame = ImageIO.read(input);

      if (frame == null) {
        throw new MediaProcessingException(
            MediaFailureReason.FRAME_EXTRACTION_FAILED);
      }

      return frame;

    } catch (IOException ex) {
      throw new MediaProcessingException(
          MediaFailureReason.FRAME_EXTRACTION_FAILED,
          ex);
    }
  }

  private FFprobeResult parseProbeResult(byte[] output) {
    try {
      return objectMapper.readValue(
          output,
          FFprobeResult.class);

    } catch (tools.jackson.core.JacksonException ex) {
      throw new MediaProcessingException(
          MediaFailureReason.VIDEO_TOOL_FAILED, ex);
    }
  }

  private VideoMetadata toMetadata(FFprobeResult result) {
    if (result == null
        || result.streams() == null
        || result.streams().isEmpty()) {

      throw invalidVideo();
    }

    var stream = result.streams().getFirst();

    if (stream.width() == null
        || stream.height() == null
        || stream.width() <= 0
        || stream.height() <= 0
        || stream.codec() == null
        || stream.codec().isBlank()) {

      throw invalidVideo();
    }

    long durationMs = resolveDuration(result, stream);

    int width = stream.width();
    int height = stream.height();

    int rotation = resolveRotation(stream);

    if (rotation == 90 || rotation == 270) {
      int temp = width;
      width = height;
      height = temp;
    }

    return new VideoMetadata(
        width,
        height,
        durationMs,
        stream.codec());
  }

  private long resolveDuration(
      FFprobeResult result,
      FFprobeResult.Stream stream) {

    String formatDuration = result.format() == null
        ? null
        : result.format().duration();

    long durationMs = parseDuration(formatDuration);

    if (durationMs <= 0) {
      durationMs = parseDuration(stream.duration());
    }

    if (durationMs <= 0) {
      throw invalidVideo();
    }

    return durationMs;
  }

  private long parseDuration(String value) {
    if (value == null
        || value.isBlank()
        || "N/A".equalsIgnoreCase(value)) {

      return -1;
    }

    try {
      return new BigDecimal(value)
          .movePointRight(3)
          .setScale(0, RoundingMode.HALF_UP)
          .longValueExact();

    } catch (NumberFormatException | ArithmeticException ex) {
      return -1;
    }
  }

  private int resolveRotation(FFprobeResult.Stream stream) {
    if (stream.sideData() == null) {
      return 0;
    }

    return stream.sideData().stream()
        .map(FFprobeResult.SideData::rotation)
        .filter(Objects::nonNull)
        .findFirst()
        .map(rotation -> Math.floorMod(rotation, 360))
        .orElse(0);
  }

  private void validateThumbnailArguments(
      double timestamp,
      int maxSize) {

    if (!Double.isFinite(timestamp)
        || timestamp < 0
        || maxSize <= 0) {

      throw new IllegalArgumentException(
          "Invalid thumbnail arguments");
    }
  }

  private boolean isJpeg(byte[] content) {
    return content.length >= 4
        && (content[0] & 0xFF) == 0xFF
        && (content[1] & 0xFF) == 0xD8
        && (content[content.length - 2] & 0xFF) == 0xFF
        && (content[content.length - 1] & 0xFF) == 0xD9;
  }

  private MediaProcessingException invalidVideo() {
    return new MediaProcessingException(
        MediaFailureReason.INVALID_VIDEO);
  }
}