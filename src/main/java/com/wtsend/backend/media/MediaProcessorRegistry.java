package com.wtsend.backend.media;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.google.common.net.MediaType;
import com.wtsend.backend.common.exception.MediaProcessingException;

@Component
public class MediaProcessorRegistry {

  private final Map<MediaType, MediaProcessor> processors;

  public MediaProcessorRegistry(List<MediaProcessor> processors) {
    Map<MediaType, MediaProcessor> registry = new HashMap<>();

    for (MediaProcessor processor : processors) {
      for (MediaType type : processor.supportedTypes()) {

        MediaProcessor previous = registry.putIfAbsent(
            type.withoutParameters(), processor);

        if (previous != null) {
          throw new IllegalStateException(
              "Duplicate media processor for type: " + type);
        }
      }
    }

    this.processors = Map.copyOf(registry);
  }

  public MediaProcessor resolve(MediaType type) {
    MediaProcessor processor = processors.get(
        type.withoutParameters());

    if (processor == null) {
      throw new MediaProcessingException(
          MediaFailureReason.UNSUPPORTED_MEDIA_TYPE);
    }

    return processor;
  }

  public boolean supports(MediaType type) {
    return processors.containsKey(type.withoutParameters());
  }
}