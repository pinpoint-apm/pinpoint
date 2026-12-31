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

package com.navercorp.pinpoint.it.plugin.anthropic;

import com.navercorp.pinpoint.it.plugin.utils.AgentPath;
import com.navercorp.pinpoint.it.plugin.utils.PluginITConstants;
import com.navercorp.pinpoint.test.plugin.api.Dependency;
import com.navercorp.pinpoint.test.plugin.api.ImportPlugin;
import com.navercorp.pinpoint.test.plugin.api.PinpointAgent;
import com.navercorp.pinpoint.test.plugin.api.PluginTest;

/**
 * One version per way the plugin finds the base URL, all with temperature/top_p/top_k:
 * 2.0.0 (lowest supported, no ClientOptions.baseUrl(): read from the backend), 2.57.0 (the last one whose
 * ClientOptions.baseUrl() is null: read from the backend) and the last 2.x release (ClientOptions.baseUrl()).
 * anthropic-java releases weekly, so the versions are pinned rather than ranged.
 */
@PluginTest
@PinpointAgent(AgentPath.PATH)
@ImportPlugin("com.navercorp.pinpoint:pinpoint-anthropic-java-plugin")
@Dependency({"com.anthropic:anthropic-java:[2.0.0],[2.57.0],[2.75.0]", PluginITConstants.VERSION})
public class AnthropicJava_2_x_IT extends AnthropicJavaITBase {
}
