package com.navercorp.pinpoint.web.webhook.facade;

import com.navercorp.pinpoint.alarm.web.service.AlarmResourceNotFoundException;
import com.navercorp.pinpoint.alarm.web.service.UserGroupMembershipValidator;
import com.navercorp.pinpoint.web.alarm.AlarmRuleValidator;
import com.navercorp.pinpoint.web.alarm.vo.Rule;
import com.navercorp.pinpoint.web.dao.AlarmDao;
import com.navercorp.pinpoint.web.webhook.model.Webhook;
import com.navercorp.pinpoint.web.webhook.service.WebhookAlarmService;
import com.navercorp.pinpoint.web.webhook.service.WebhookService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WebhookAlarmServiceFacadeImplTest {

    private static final String SECRET_URL = "https://hooks.slack.com/services/T000/B000/secret-token";

    private final WebhookAlarmService webhookAlarmService = mock(WebhookAlarmService.class);
    private final WebhookService webhookService = mock(WebhookService.class);
    private final AlarmDao alarmDao = mock(AlarmDao.class);
    private final UserGroupMembershipValidator membershipValidator = mock(UserGroupMembershipValidator.class);
    private final WebhookAlarmServiceFacadeImpl facade = new WebhookAlarmServiceFacadeImpl(
            webhookAlarmService, webhookService, alarmDao, new AlarmRuleValidator(alarmDao, membershipValidator));

    @Test
    void ruleForANonMemberGroupIsNotInserted() {
        doThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST)).when(membershipValidator).validate(any());

        assertThatThrownBy(() -> facade.insertRuleWithWebhooks(rule(null, "app"), List.of("1")))
                .isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(alarmDao, webhookAlarmService);
    }

    @Test
    void ruleWithAnotherApplicationsWebhookIsNotInserted() {
        when(webhookService.selectWebhook("1")).thenReturn(webhook("1", "other-app", SECRET_URL));

        assertThatThrownBy(() -> facade.insertRuleWithWebhooks(rule(null, "app"), List.of("1")))
                .isInstanceOf(AlarmResourceNotFoundException.class);
        verifyNoInteractions(alarmDao, webhookAlarmService);
    }

    @Test
    void ruleOfAnotherApplicationIsNotUpdated() {
        when(alarmDao.selectRuleByRuleId("1")).thenReturn(rule("1", "other-app"));

        assertThatThrownBy(() -> facade.updateRuleWithWebhooks(rule("1", "app"), List.of()))
                .isInstanceOf(AlarmResourceNotFoundException.class);
        verify(alarmDao, never()).updateRule(any());
        verifyNoInteractions(webhookAlarmService);
    }

    @Test
    void webhooksOfAnotherApplicationsRuleAreNotRead() {
        when(alarmDao.selectRuleByRuleId("10")).thenReturn(rule("10", "other-app"));

        assertThatThrownBy(() -> facade.getWebhooks("app", "10"))
                .isInstanceOf(AlarmResourceNotFoundException.class);
        verify(webhookService, never()).selectWebhookByRuleId(anyString());
    }

    @Test
    void webhookOfAnotherApplicationIsNotDeleted() {
        when(webhookService.selectWebhook("1")).thenReturn(webhook("1", "other-app", SECRET_URL));

        assertThatThrownBy(() -> facade.deleteWebhook(webhook("1", "app", null)))
                .isInstanceOf(AlarmResourceNotFoundException.class);
        verify(webhookService, never()).deleteWebhook(any());
    }

    @Test
    void webhookOfAnotherApplicationIsNotUpdated() {
        when(webhookService.selectWebhook("1")).thenReturn(webhook("1", "other-app", SECRET_URL));

        assertThatThrownBy(() -> facade.updateWebhook(webhook("1", "app", "https://attacker.example.com")))
                .isInstanceOf(AlarmResourceNotFoundException.class);
        verify(webhookService, never()).updateWebhook(any());
    }

    @Test
    void updateWithoutUrlKeepsTheStoredUrl() {
        assertUpdateKeepsTheStoredUrl("");
    }

    @Test
    void updateWithTheMaskedUrlKeepsTheStoredUrl() {
        assertUpdateKeepsTheStoredUrl("https://hooks.slack.com/***");
    }

    private void assertUpdateKeepsTheStoredUrl(String url) {
        when(webhookService.selectWebhook("1")).thenReturn(webhook("1", "app", SECRET_URL));
        Webhook request = webhook("1", "app", url);
        request.setAlias("renamed");

        facade.updateWebhook(request);

        Webhook saved = savedWebhook();
        assertThat(saved.getUrl()).isEqualTo(SECRET_URL);
        assertThat(saved.getAlias()).isEqualTo("renamed");
    }

    @Test
    void updateWithAnInvalidUrlIsRejected() {
        when(webhookService.selectWebhook("1")).thenReturn(webhook("1", "app", SECRET_URL));

        assertThatThrownBy(() -> facade.updateWebhook(webhook("1", "app", "ftp://hooks.slack.com/x")))
                .isInstanceOf(IllegalArgumentException.class);
        verify(webhookService, never()).updateWebhook(any());
    }

    private Webhook savedWebhook() {
        ArgumentCaptor<Webhook> captor = ArgumentCaptor.forClass(Webhook.class);
        verify(webhookService).updateWebhook(captor.capture());
        return captor.getValue();
    }

    private static Webhook webhook(String webhookId, String applicationName, String url) {
        return new Webhook(webhookId, "alias", url, applicationName);
    }

    private static Rule rule(String ruleId, String applicationName) {
        Rule rule = new Rule(applicationName, "SPRING_BOOT", "SLOW COUNT", 1, "team-a", false, true, true, "");
        rule.setRuleId(ruleId);
        return rule;
    }
}
