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
package com.navercorp.pinpoint.alarm.sender;

/**
 * The colors of the alarm emails. Mail clients drop CSS variables, so the templates inline these
 * values. Each one is the web UI color named next to it (web-frontend packages/ui: the
 * {@code --ui-*} tokens in globals.css and the Tailwind 4 palette); change both together.
 */
public record AlarmEmailPalette(String primary,
                                String white,
                                String foreground,
                                String text,
                                String textStrong,
                                String textSecondary,
                                String muted,
                                String border,
                                String fill,
                                String subtleFill,
                                String danger,
                                String critical,
                                String warning,
                                String change,
                                String unknown) {

    public static final AlarmEmailPalette WEB = new AlarmEmailPalette(
            "#469ae4", // --ui-primary
            "#ffffff", // white
            "#020817", // --ui-foreground
            "#0f172b", // slate-900
            "#314158", // slate-700
            "#45556c", // slate-600
            "#64748b", // --ui-muted-foreground
            "#e2e8f0", // --ui-border
            "#f1f5f9", // --ui-secondary
            "#f8fafc", // slate-50
            "#e7000b", // red-600
            "#fb2c36", // status-fail (red-500)
            "#ff6900", // status-warn (orange-500)
            "#45556c", // slate-600
            "#64748b"  // --ui-muted-foreground
    );
}
