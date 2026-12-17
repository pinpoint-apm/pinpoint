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

import com.anthropic.models.messages.ThinkingConfigDisabled;
import com.anthropic.models.messages.ThinkingConfigParam;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

public class AnthropicAttributesTest {

    @Test
    public void unionVariant_ofSdkObject() {
        final ThinkingConfigParam disabled = ThinkingConfigParam.ofDisabled(ThinkingConfigDisabled.builder().build());
        Assertions.assertEquals("disabled", AnthropicAttributes.unionVariant(disabled.toString()));
    }

    /** Variants that anthropic-java added to ThinkingConfigParam after 2.2.0, as its toString() prints them. */
    @Test
    public void unionVariant_newerVariants() {
        Assertions.assertEquals("adaptive",
                AnthropicAttributes.unionVariant("ThinkingConfigParam{adaptive=ThinkingConfigAdaptive{type=adaptive, additionalProperties={}}}"));
        Assertions.assertEquals("between_tools",
                AnthropicAttributes.unionVariant("ThinkingConfigParam{betweenTools=ThinkingConfigBetweenTools{type=between_tools, additionalProperties={}}}"));
    }

    @Test
    public void unionVariant_unknownOrMalformed() {
        // JSON that the SDK version does not model
        Assertions.assertNull(AnthropicAttributes.unionVariant("ThinkingConfigParam{_unknown={type=future}}"));
        Assertions.assertNull(AnthropicAttributes.unionVariant(null));
        Assertions.assertNull(AnthropicAttributes.unionVariant(""));
        Assertions.assertNull(AnthropicAttributes.unionVariant("ThinkingConfigParam"));
        Assertions.assertNull(AnthropicAttributes.unionVariant("ThinkingConfigParam{=x}"));
        Assertions.assertNull(AnthropicAttributes.unionVariant("ThinkingConfigParam{some value}"));
        Assertions.assertNull(AnthropicAttributes.unionVariant("Wrapper{a b=c}"));
    }
}
