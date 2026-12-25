package com.wtsend.backend.media.video;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.springframework.stereotype.Component;

import com.wtsend.backend.common.exception.MediaProcessingException;
import com.wtsend.backend.media.MediaFailureReason;

@Component
public class FFmpegProcessRunner {

  public byte[] execute(
      List<String> command,
      Duration timeout,
      int maxOutputBytes) {

    if (maxOutputBytes <= 0
        || maxOutputBytes == Integer.MAX_VALUE) {
      throw new IllegalArgumentException(
          "Invalid output limit");
    }

    Process process = start(command);

    FutureTask<byte[]> outputTask = new FutureTask<>(() -> {
      try (var input = process.getInputStream()) {

        byte[] output = input.readNBytes(maxOutputBytes + 1);

        if (output.length > maxOutputBytes) {
          process.destroyForcibly();

          throw new MediaProcessingException(
              MediaFailureReason.PROCESS_OUTPUT_TOO_LARGE);
        }

        return output;
      }
    });

    Thread outputReader = Thread.ofVirtual()
        .name("ffmpeg-output-reader")
        .start(outputTask);

    long startedAt = System.nanoTime();

    try {
      process.getOutputStream().close();

      boolean completed = process.waitFor(
          timeout.toNanos(),
          TimeUnit.NANOSECONDS);

      if (!completed) {
        throw new MediaProcessingException(
            MediaFailureReason.PROCESS_TIMEOUT);
      }

      long remaining = timeout.toNanos()
          - (System.nanoTime() - startedAt);

      byte[] output = outputTask.get(
          Math.max(0, remaining),
          TimeUnit.NANOSECONDS);

      if (process.exitValue() != 0) {
        throw new MediaProcessingException(
            MediaFailureReason.VIDEO_TOOL_FAILED);
      }

      return output;

    } catch (InterruptedException ex) {
      Thread.currentThread().interrupt();

      throw new MediaProcessingException(
          MediaFailureReason.PROCESS_INTERRUPTED, ex);

    } catch (TimeoutException ex) {
      throw new MediaProcessingException(
          MediaFailureReason.PROCESS_TIMEOUT, ex);

    } catch (ExecutionException ex) {
      if (ex.getCause() instanceof MediaProcessingException cause) {
        throw cause;
      }

      throw new MediaProcessingException(
          MediaFailureReason.PROCESS_ERROR,
          ex.getCause());

    } catch (IOException ex) {
      throw new MediaProcessingException(
          MediaFailureReason.PROCESS_ERROR, ex);

    } finally {
      if (process.isAlive()) {
        process.destroyForcibly();
      }

      outputTask.cancel(true);
      outputReader.interrupt();
    }
  }

  private Process start(List<String> command) {
    try {
      return new ProcessBuilder(command)
          .redirectError(ProcessBuilder.Redirect.DISCARD)
          .start();

    } catch (IOException ex) {
      throw new MediaProcessingException(
          MediaFailureReason.VIDEO_TOOL_UNAVAILABLE, ex);
    }
  }
}