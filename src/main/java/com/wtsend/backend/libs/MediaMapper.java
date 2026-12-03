package com.wtsend.backend.libs;

import java.time.Duration;

import org.springframework.stereotype.Component;

import com.wtsend.backend.dto.response.MediaResponse;
import com.wtsend.backend.model.Media;
import com.wtsend.backend.services.interfaces.IStorageService;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class MediaMapper {

  private final IStorageService storageService;
  private static final Duration GET_TTL = Duration.ofMinutes(10);

  public MediaResponse toResponse(Media m) {
    String thumb = m.getThumbnailKey() == null ? null : storageService.presignGet(m.getThumbnailKey(), GET_TTL).key();
    return new MediaResponse(m.getId(), m.getOriginalName(), m.getContentType(),
        m.getSizeBytes(), m.getStatus(), m.getWidth(), m.getHeight(),
        m.getDurationSec(), thumb);
  }
}
