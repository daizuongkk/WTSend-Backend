package com.wtsend.backend.media.video;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

@JsonIgnoreProperties(ignoreUnknown = true)
public record FFprobeResult(
    List<Stream> streams,
    Format format) {

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Stream(
      @JsonProperty("codec_name") String codec,

      Integer width,
      Integer height,

      String duration,

      @JsonProperty("side_data_list") List<SideData> sideData) {
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record Format(
      String duration,

      @JsonProperty("format_name") String formatName) {
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record SideData(
      Integer rotation) {
  }
}