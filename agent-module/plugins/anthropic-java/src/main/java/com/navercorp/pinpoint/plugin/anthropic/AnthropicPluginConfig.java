/*
 * Copyright 2026 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.navercorp.pinpoint.plugin.anthropic;

import com.navercorp.pinpoint.bootstrap.config.ProfilerConfig;

import java.util.Objects;

public class AnthropicPluginConfig {
    private final boolean enable;
    private final boolean streamEnable;
    private final boolean asyncEnable;
    private final boolean markError;

    public AnthropicPluginConfig(ProfilerConfig config) {
        Objects.requireNonNull(config, "config");
        this.enable = config.readBoolean("profiler.anthropic.enable", true);
        this.streamEnable = config.readBoolean("profiler.anthropic.stream.enable", true);
        this.asyncEnable = config.readBoolean("profiler.anthropic.async.enable", true);
        this.markError = isMarkError(config);
    }

    public static boolean isMarkError(ProfilerConfig config) {
        return config.readBoolean("profiler.anthropic.mark.error", true);
    }

    public boolean isEnable() {
        return enable;
    }

    public boolean isStreamEnable() {
        return streamEnable;
    }

    public boolean isAsyncEnable() {
        return asyncEnable;
    }

    @Override
    public String toString() {
        return "AnthropicPluginConfig{" +
                "enable=" + enable +
                ", streamEnable=" + streamEnable +
                ", asyncEnable=" + asyncEnable +
                ", markError=" + markError +
                '}';
    }
}
