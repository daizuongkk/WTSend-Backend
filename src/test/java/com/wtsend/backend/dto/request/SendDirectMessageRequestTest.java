package com.wtsend.backend.dto.request;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.wtsend.backend.dto.MessageType;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

/**
 * Bean validation runs before the controller, so a constraint here can make a
 * service branch unreachable without any test in {@code MessageServiceTest}
 * noticing -- those call the service directly and never see the validator.
 */
class SendDirectMessageRequestTest {

  private static ValidatorFactory factory;
  private static Validator validator;

  @BeforeAll
  static void openValidator() {
    factory = Validation.buildDefaultValidatorFactory();
    validator = factory.getValidator();
  }

  @AfterAll
  static void closeValidator() {
    factory.close();
  }

  private static SendDirectMessageRequest request(
      String recipientId,
      Long conversationId,
      String content,
      MessageType type,
      UUID mediaId) {

    return SendDirectMessageRequest.builder()
        .clientMessageId(UUID.randomUUID())
        .recipientId(recipientId)
        .conversationId(conversationId)
        .content(content)
        .type(type)
        .mediaId(mediaId)
        .build();
  }

  @Test
  void aNullConversationIdIsValid() {
    // The first message to a friend carries no conversation id.
    var violations = validator.validate(
        request("bob-id", null, "hi", MessageType.TEXT, null));

    assertThat(violations).isEmpty();
  }

  @Test
  void aMediaOnlyMessageIsValid() {
    // Media is uploaded separately and referenced through mediaId.
    var violations = validator.validate(
        request("bob-id", 1L, null, MessageType.IMAGE, UUID.randomUUID()));

    assertThat(violations).isEmpty();
  }

  @Test
  void aRecipientIdIsStillRequired() {
    var violations = validator.validate(
        request("  ", null, "hi", MessageType.TEXT, null));

    assertThat(violations)
        .extracting(v -> v.getPropertyPath().toString())
        .containsExactly("recipientId");
  }

  @Test
  void aClientMessageIdIsRequired() {
    var request = SendDirectMessageRequest.builder()
        .recipientId("bob-id")
        .content("hi")
        .type(MessageType.TEXT)
        .build();

    var violations = validator.validate(request);

    assertThat(violations)
        .extracting(v -> v.getPropertyPath().toString())
        .containsExactly("clientMessageId");
  }

  @Test
  void aMessageTypeIsRequired() {
    var request = SendDirectMessageRequest.builder()
        .clientMessageId(UUID.randomUUID())
        .recipientId("bob-id")
        .content("hi")
        .build();

    var violations = validator.validate(request);

    assertThat(violations)
        .extracting(v -> v.getPropertyPath().toString())
        .containsExactly("type");
  }

  @Test
  void contentCannotExceed16000Characters() {
    var request = request(
        "bob-id",
        null,
        "a".repeat(16001),
        MessageType.TEXT,
        null);

    var violations = validator.validate(request);

    assertThat(violations)
        .extracting(v -> v.getPropertyPath().toString())
        .containsExactly("content");
  }

  @Test
  void contentAtMaximumLengthIsValid() {
    var request = request(
        "bob-id",
        null,
        "a".repeat(16000),
        MessageType.TEXT,
        null);

    assertThat(validator.validate(request)).isEmpty();
  }
}