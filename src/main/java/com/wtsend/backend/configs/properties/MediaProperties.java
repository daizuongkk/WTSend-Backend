package com.wtsend.backend.configs.properties;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

@Validated
@ConfigurationProperties(prefix = "media")
public record MediaProperties(

    @Valid @NotNull Upload upload,

    @Valid @NotNull Download download

) {

  public record Upload(
      @NotNull Duration ttl,
      @NotNull DataSize maxImageSize,
      @NotNull DataSize maxVideoSize,
      @NotNull DataSize maxDocumentSize) {
  }

  public record Download(
      @NotNull Duration ttl) {
  }
}