package com.navercorp.pinpoint.batch.alarm.sender;

import com.navercorp.pinpoint.batch.alarm.checker.AlarmCheckerInterface;

public class WebhookSenderEmptyImpl implements WebhookSender {
    @Override
    public void sendWebhook(AlarmCheckerInterface checker, int sequenceCount) {
        // empty
    }
}
