package com.wtsend.backend.common.exception;

import com.wtsend.backend.media.MediaFailureReason;

import lombok.Getter;

@Getter
public class MediaProcessingException extends RuntimeException {

  private final MediaFailureReason reason;

  public MediaProcessingException(MediaFailureReason reason) {
    super(reason.name());
    this.reason = reason;
  }

  public MediaProcessingException(
      MediaFailureReason reason,
      Throwable cause) {

    super(reason.name(), cause);
    this.reason = reason;
  }
}