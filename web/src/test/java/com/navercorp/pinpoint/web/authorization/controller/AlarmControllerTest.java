package com.navercorp.pinpoint.web.authorization.controller;

import com.navercorp.pinpoint.alarm.web.service.AlarmResourceNotFoundException;
import com.navercorp.pinpoint.web.alarm.AlarmRuleValidator;
import com.navercorp.pinpoint.web.alarm.vo.Rule;
import com.navercorp.pinpoint.web.alarm.vo.RuleDeleteRequest;
import com.navercorp.pinpoint.web.service.AlarmService;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class AlarmControllerTest {

    private final AlarmService alarmService = mock(AlarmService.class);
    private final AlarmRuleValidator ruleValidator = mock(AlarmRuleValidator.class);
    private final AlarmController controller = new AlarmController(alarmService, ruleValidator);

    @Test
    void permissionsAreCheckedOnTheDefaultService() {
        assertThat(Arrays.stream(AlarmController.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(PreAuthorize.class))
                .map(m -> m.getAnnotation(PreAuthorize.class).value()))
                .isNotEmpty()
                .allSatisfy(expression -> assertThat(expression).contains("('DEFAULT', "));
    }

    @Test
    void rejectedInsertDoesNotWrite() {
        doThrow(new ResponseStatusException(HttpStatus.BAD_REQUEST)).when(ruleValidator).validateInsert(any());

        assertThatThrownBy(() -> controller.insertRule(rule(null)))
                .isInstanceOf(ResponseStatusException.class);
        verifyNoInteractions(alarmService);
    }

    @Test
    void rejectedUpdateDoesNotWrite() {
        doThrow(new AlarmResourceNotFoundException("Rule not found")).when(ruleValidator).validateUpdate(any());

        assertThatThrownBy(() -> controller.updateRule(rule("1")))
                .isInstanceOf(AlarmResourceNotFoundException.class);
        verifyNoInteractions(alarmService);
    }

    @Test
    void deleteOfAnotherApplicationsRuleDoesNotWrite() {
        doThrow(new AlarmResourceNotFoundException("Rule not found")).when(ruleValidator).requireRule("1", "app");

        assertThatThrownBy(() -> controller.deleteRule(new RuleDeleteRequest("1", "app", false)))
                .isInstanceOf(AlarmResourceNotFoundException.class);
        verifyNoInteractions(alarmService);
    }

    private static Rule rule(String ruleId) {
        Rule rule = new Rule("app", "SPRING_BOOT", "SLOW COUNT", 1, "team-a", false, true, false, "");
        rule.setRuleId(ruleId);
        return rule;
    }
}
