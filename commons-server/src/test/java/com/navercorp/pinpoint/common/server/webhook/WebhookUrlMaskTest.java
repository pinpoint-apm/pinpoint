/*
 * Copyright 2026 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.navercorp.pinpoint.common.server.webhook;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookUrlMaskTest {

    @Test
    void keepsOnlySchemeAndHost() {
        assertThat(WebhookUrlMask.mask("https://user:pw@hooks.slack.com:8443/services/T000/B000/secret?x=1#f"))
                .isEqualTo("https://hooks.slack.com/***");
    }

    @Test
    void hidesAnUnparseableUrlCompletely() {
        assertThat(WebhookUrlMask.mask("not a url")).isEqualTo("***");
        assertThat(WebhookUrlMask.mask(null)).isNull();
    }

    @Test
    void recognizesOnlyAMaskedUrl() {
        assertThat(WebhookUrlMask.isMasked("https://hooks.slack.com/***")).isTrue();
        assertThat(WebhookUrlMask.isMasked("***")).isTrue();
        assertThat(WebhookUrlMask.isMasked("https://hooks.slack.com/services/T000/B000/secret")).isFalse();
        assertThat(WebhookUrlMask.isMasked("https://hooks.slack.com")).isFalse();
        assertThat(WebhookUrlMask.isMasked(null)).isFalse();
    }
}
