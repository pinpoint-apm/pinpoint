package com.navercorp.pinpoint.web.authorization.controller;

import com.navercorp.pinpoint.web.webhook.facade.WebhookAlarmServiceFacade;
import com.navercorp.pinpoint.web.webhook.model.Webhook;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.server.ResponseStatusException;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WebhookControllerTest {

    private final WebhookAlarmServiceFacade facade = mock(WebhookAlarmServiceFacade.class);
    private final WebhookController controller = new WebhookController(facade);

    @Test
    void everyEndpointIsAuthorizedOnTheDefaultService() {
        List<Method> endpoints = Arrays.stream(WebhookController.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(GetMapping.class) || m.isAnnotationPresent(PostMapping.class)
                        || m.isAnnotationPresent(PutMapping.class) || m.isAnnotationPresent(DeleteMapping.class))
                .toList();

        assertThat(endpoints).isNotEmpty().allSatisfy(m -> {
            PreAuthorize preAuthorize = m.getAnnotation(PreAuthorize.class);
            assertThat(preAuthorize).isNotNull();
            assertThat(preAuthorize.value()).contains("('DEFAULT', ");
        });
    }

    @Test
    void readMasksTheUrl() {
        when(facade.getWebhooks("app", null)).thenReturn(List.of(
                new Webhook("1", "alias", "https://hooks.slack.com/services/T000/B000/secret-token", "app")));

        List<Webhook> webhooks = controller.getWebhook("app", null);

        assertThat(webhooks).extracting(Webhook::getUrl).containsExactly("https://hooks.slack.com/***");
    }

    @Test
    void readHidesAnAliasThatIsTheUrl() {
        String url = "https://hooks.slack.com/services/T000/B000/secret-token";
        when(facade.getWebhooks("app", null)).thenReturn(List.of(new Webhook("1", url, url, "app")));

        List<Webhook> webhooks = controller.getWebhook("app", null);

        assertThat(webhooks).extracting(Webhook::getAlias).containsOnlyNulls();
    }

    @Test
    void writeWithoutApplicationIsRejected() {
        Webhook webhook = new Webhook("1", "alias", "https://example.com", null);

        assertThatThrownBy(() -> controller.deleteWebhook(webhook))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyNoInteractions(facade);
    }
}
