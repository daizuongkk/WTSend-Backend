package com.wtsend.backend.media;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Set;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.stereotype.Component;

import com.google.common.net.MediaType;
import com.wtsend.backend.common.exception.MediaProcessingException;
import com.wtsend.backend.configs.properties.MediaProperties;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class PdfProcessor implements MediaProcessor {

  private final MediaProperties properties;
  private final ThumbnailGenerator thumbnailGenerator;

  @Override
  public Set<MediaType> supportedTypes() {
    return Set.of(MediaType.PDF);
  }

  @Override
  public MediaProcessingResult process(Path source) {

    try (var document = Loader.loadPDF(source.toFile())) {

      if (document.isEncrypted()) {
        throw new MediaProcessingException(
            MediaFailureReason.ENCRYPTED_PDF);
      }

      int pageCount = document.getNumberOfPages();

      validatePageCount(pageCount);

      var page = document.getPage(0);
      var cropBox = page.getCropBox();

      float width = cropBox.getWidth();
      float height = cropBox.getHeight();

      if (!Float.isFinite(width)
          || !Float.isFinite(height)
          || width <= 0
          || height <= 0) {
        throw new MediaProcessingException(
            MediaFailureReason.INVALID_PDF);
      }

      float scale = Math.min(
          1.0f,
          properties.processing().thumbnail().maxSize()
              / Math.max(width, height));

      var renderer = new PDFRenderer(document);
      renderer.setSubsamplingAllowed(true);

      var image = renderer.renderImage(
          0,
          scale,
          ImageType.RGB);

      try {
        return MediaProcessingResult.builder()
            .metadata(MediaMetadata.builder()
                .pageCount(pageCount)
                .build())
            .thumbnail(thumbnailGenerator.generate(image))
            .build();

      } finally {
        image.flush();
      }

    } catch (InvalidPasswordException ex) {
      throw new MediaProcessingException(
          MediaFailureReason.ENCRYPTED_PDF, ex);

    } catch (IOException ex) {
      throw new MediaProcessingException(
          MediaFailureReason.INVALID_PDF, ex);
    }
  }

  private void validatePageCount(int pageCount) {
    if (pageCount <= 0) {
      throw new MediaProcessingException(
          MediaFailureReason.INVALID_PDF);
    }

    if (pageCount > properties.processing().pdf().maxPages()) {
      throw new MediaProcessingException(
          MediaFailureReason.PDF_TOO_MANY_PAGES);
    }
  }
}