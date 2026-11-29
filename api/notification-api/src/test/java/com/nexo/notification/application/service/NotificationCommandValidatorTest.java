package com.nexo.notification.application.service;

import com.nexo.notification.domain.exception.InvalidNotificationCommandException;
import com.nexo.notification.domain.messaging.NotificationCommand;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

@DisplayName("Raw HTML in notification commands")
class NotificationCommandValidatorTest {

    private final NotificationCommandValidator validator =
            new NotificationCommandValidator(mock(NotificationCategoryService.class));

    private static NotificationCommand rawEmail() {
        return new NotificationCommand(1, UUID.randomUUID(), Instant.now(), null, "SYSTEM", null, null,
                new NotificationCommand.Recipient(null, "victim@example.com", null, null), null,
                new NotificationCommand.EmailMessage(null, null, "Urgent", "<a href=\"https://evil\">click</a>"));
    }

    @Test
    @DisplayName("a command carrying its own HTML is refused by default")
    void rawHtmlIsRefused() {
        assertThatThrownBy(() -> validator.validate(rawEmail()))
                .isInstanceOf(InvalidNotificationCommandException.class)
                .hasMessageContaining("template");
    }

    @Test
    @DisplayName("it can be allowed explicitly")
    void rawHtmlCanBeEnabled() {
        ReflectionTestUtils.setField(validator, "allowRawHtml", true);
        assertThatCode(() -> validator.validate(rawEmail())).doesNotThrowAnyException();
    }
}
