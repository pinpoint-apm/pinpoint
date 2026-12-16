package com.navercorp.pinpoint.profiler.context.errorhandler;

import com.navercorp.pinpoint.bootstrap.config.ProfilerConfig;
import com.navercorp.pinpoint.bootstrap.config.ProfilerConfigLoader;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class OptionKeyTest {

    @Test
    public void getKey() {
        String abc = OptionKey.getKey("handlerId", OptionKey.CLASSNAME);
        assertEquals("profiler.ignore-error-handler.handlerId.class-name", abc);
    }

    @Test
    public void readPattern() {
        Properties properties = new Properties();
        properties.put(OptionKey.getClassName("handler"), "java.lang.RuntimeException");
        ProfilerConfig config = ProfilerConfigLoader.load(properties);

        Map<String, String> kv = config.readPattern(OptionKey.PATTERN_REGEX);
        assertThat(kv)
                .hasSize(1)
                .containsEntry(OptionKey.getClassName("handler"), "java.lang.RuntimeException");
    }
}