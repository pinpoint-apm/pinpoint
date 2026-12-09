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

import java.net.URI;

/**
 * Providers such as Slack put the credential in the path of a webhook url, so a url leaves the server only in this form.
 */
public final class WebhookUrlMask {

    private static final String MASK = "***";

    private WebhookUrlMask() {
    }

    public static String mask(String url) {
        if (url == null) {
            return null;
        }
        try {
            URI uri = URI.create(url);
            if (uri.getScheme() != null && uri.getHost() != null) {
                return uri.getScheme() + "://" + uri.getHost() + "/" + MASK;
            }
        } catch (IllegalArgumentException ignored) {
        }
        return MASK;
    }

    public static boolean isMasked(String url) {
        return url != null && url.equals(mask(url));
    }
}
