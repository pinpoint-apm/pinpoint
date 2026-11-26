/*
 * Copyright 2026 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.navercorp.pinpoint.alarm.service;

import tools.jackson.core.JacksonException;
import com.navercorp.pinpoint.alarm.sender.AlarmSendException;
import com.navercorp.pinpoint.alarm.vo.AlarmNotificationOutbox;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * Sends claimed notification snapshots without holding a database transaction.
 */
@Service
public class AlarmNotificationDispatcher {

    /**
     * alarm_notification_outbox.attempt_count is TINYINT UNSIGNED, so 255 is the highest value
     * it can hold. A claim beyond the budget still increments once before the row is marked
     * dead, so the budget itself has to stop one short of the column.
     */
    private static final int MAX_ATTEMPT_COUNT = 254;

    private static final Logger logger = LogManager.getLogger(AlarmNotificationDispatcher.class);
    private static final List<Duration> DEFAULT_BACKOFF = List.of(
            Duration.ofMinutes(1),
            Duration.ofMinutes(5),
            Duration.ofMinutes(15),
            Duration.ofHours(1));

    private final AlarmNotificationOutboxClaimService claimService;
    private final AlarmNotificationService notificationService;
    private final AlarmNotificationResultService resultService;
    private final int batchSize;
    private final int maxAttempts;
    private final Duration leaseDuration;
    private final Clock clock;

    @Autowired
    public AlarmNotificationDispatcher(
            AlarmNotificationOutboxClaimService claimService,
            AlarmNotificationService notificationService,
            AlarmNotificationResultService resultService,
            @Value("${pinpoint.modules.batch.alarm.outbox.batchSize:100}") int batchSize,
            @Value("${pinpoint.modules.batch.alarm.outbox.maxAttempts:5}") int maxAttempts,
            @Value("${pinpoint.modules.batch.alarm.outbox.leaseSec:60}") long leaseSec) {
        this(claimService, notificationService, resultService, batchSize, maxAttempts,
                Duration.ofSeconds(leaseSec));
    }

    public AlarmNotificationDispatcher(AlarmNotificationOutboxClaimService claimService,
                                       AlarmNotificationService notificationService,
                                       AlarmNotificationResultService resultService,
                                       int batchSize,
                                       int maxAttempts,
                                       Duration leaseDuration) {
        this(claimService, notificationService, resultService, batchSize, maxAttempts,
                leaseDuration, Clock.systemUTC());
    }

    AlarmNotificationDispatcher(AlarmNotificationOutboxClaimService claimService,
                                AlarmNotificationService notificationService,
                                AlarmNotificationResultService resultService,
                                int batchSize,
                                int maxAttempts,
                                Duration leaseDuration,
                                Clock clock) {
        this.claimService = Objects.requireNonNull(claimService, "claimService");
        this.notificationService = Objects.requireNonNull(notificationService, "notificationService");
        this.resultService = Objects.requireNonNull(resultService, "resultService");
        if (batchSize <= 0) {
            throw new IllegalArgumentException("batchSize must be greater than zero");
        }
        if (maxAttempts <= 0 || maxAttempts > MAX_ATTEMPT_COUNT) {
            throw new IllegalArgumentException(
                    "maxAttempts must be between 1 and " + MAX_ATTEMPT_COUNT);
        }
        this.batchSize = batchSize;
        this.maxAttempts = maxAttempts;
        this.leaseDuration = Objects.requireNonNull(leaseDuration, "leaseDuration");
        if (leaseDuration.isZero() || leaseDuration.isNegative()) {
            throw new IllegalArgumentException("leaseDuration must be greater than zero");
        }
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * @return how many of the claimed deliveries were actually attempted
     */
    public int dispatch() {
        LocalDateTime claimTime = LocalDateTime.now(clock);
        List<AlarmNotificationOutbox> deliveries = claimService.claim(batchSize, claimTime, leaseDuration);

        // Sends happen one at a time and each can take as long as its provider does, so a full
        // batch can easily outlast the lease it was claimed under. Once that happens another
        // dispatcher may claim the rows still waiting here, and the two can send the same
        // notification. No send is started after the lease has lapsed, which leaves the rest
        // claimable for the next run. The send already running when it lapses is not bounded by
        // this -- that one row can still be claimed and sent again while it finishes.
        LocalDateTime leaseExpiry = claimTime.plus(leaseDuration);
        int attempted = 0;
        for (AlarmNotificationOutbox delivery : deliveries) {
            if (!LocalDateTime.now(clock).isBefore(leaseExpiry)) {
                logger.warn("Lease ran out with {} of {} deliveries left; they stay claimable "
                                + "and the next run picks them up",
                        deliveries.size() - attempted, deliveries.size());
                break;
            }
            dispatch(delivery);
            attempted++;
        }
        return attempted;
    }

    private void dispatch(AlarmNotificationOutbox delivery) {
        // Claiming increments attempt_count, and lease recovery claims a row whose worker died
        // before it could record a result -- so a row can come back with its budget already
        // spent. Without this it would be sent again on every recovery and the counter would
        // climb until the increment overflowed TINYINT UNSIGNED, and because a claim updates
        // the whole batch in one statement, that one row would fail every later claim.
        if (delivery.getAttemptCount() > maxAttempts) {
            if (resultService.markDead(delivery)) {
                logger.error("Alarm notification delivery is dead after lease recovery exhausted "
                                + "its attempts: delivery_id={}, history_id={}, channel_id={}, attempt_count={}",
                        delivery.getId(), delivery.getHistoryId(), delivery.getChannelId(), delivery.getAttemptCount());
            }
            return;
        }
        if (delivery.getAvailableAt() != null && !LocalDateTime.now(clock).isBefore(delivery.getAvailableAt())) {
            logger.warn("Skipping delivery because lease expired before send: delivery_id={}", delivery.getId());
            return;
        }
        try {
            notificationService.deliver(delivery);
        } catch (RuntimeException sendFailure) {
            try {
                recordFailure(delivery, sendFailure);
            } catch (RuntimeException resultFailure) {
                logger.error("Failed to record alarm notification failure; lease recovery will retry it: "
                                + "delivery_id={}", delivery.getId(), resultFailure);
            }
            return;
        }

        try {
            if (!resultService.markSent(delivery, LocalDateTime.now(clock))) {
                logger.warn("Delivery result was not recorded because its claim expired: delivery_id={}",
                        delivery.getId());
            }
        } catch (RuntimeException resultFailure) {
            logger.error("Failed to record successful alarm notification; lease recovery may send it again: "
                            + "delivery_id={}", delivery.getId(), resultFailure);
        }
    }

    private void recordFailure(AlarmNotificationOutbox delivery, RuntimeException failure) {
        boolean exhausted = delivery.getAttemptCount() >= maxAttempts;
        if (exhausted || isPermanent(failure)) {
            if (resultService.markDead(delivery)) {
                logger.error("Alarm notification delivery is dead: delivery_id={}, history_id={}, channel_id={}, "
                                + "attempt_count={}, failure={}",
                        delivery.getId(), delivery.getHistoryId(), delivery.getChannelId(), delivery.getAttemptCount(),
                        AlarmSendException.describe(failure),
                        AlarmSendException.stackTraceOf(failure));
            } else {
                logger.warn("Dead result was ignored because the delivery claim expired: delivery_id={}",
                        delivery.getId());
            }
            return;
        }

        Duration delay = DEFAULT_BACKOFF.get(Math.min(
                Math.max(delivery.getAttemptCount() - 1, 0), DEFAULT_BACKOFF.size() - 1));
        LocalDateTime availableAt = LocalDateTime.now(clock).plus(delay);
        if (resultService.scheduleRetry(delivery, availableAt)) {
            logger.warn("Alarm notification delivery scheduled for retry: "
                            + "delivery_id={}, attempt_count={}, next={}, failure={}",
                    delivery.getId(), delivery.getAttemptCount(), availableAt, AlarmSendException.describe(failure),
                    AlarmSendException.stackTraceOf(failure));
        } else {
            logger.warn("Retry result was ignored because the delivery claim expired: delivery_id={}",
                    delivery.getId());
        }
    }

    private boolean isPermanent(Throwable failure) {
        for (Throwable current = failure; current != null; current = current.getCause()) {
            if (current instanceof HttpClientErrorException clientError) {
                int status = clientError.getStatusCode().value();
                return status != 408 && status != 429;
            }
            if (current instanceof JacksonException || current instanceof IllegalArgumentException) {
                return true;
            }
        }
        return failure instanceof AlarmSendException && failure.getCause() == null;
    }

}
