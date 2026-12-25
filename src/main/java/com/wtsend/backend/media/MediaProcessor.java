package com.wtsend.backend.media;

import java.nio.file.Path;
import java.util.Set;

import com.google.common.net.MediaType;

public interface MediaProcessor {

  Set<MediaType> supportedTypes();

  MediaProcessingResult process(Path source);
}