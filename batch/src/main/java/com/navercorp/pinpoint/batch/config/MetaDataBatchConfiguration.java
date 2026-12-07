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

package com.navercorp.pinpoint.batch.config;

import com.navercorp.pinpoint.batch.common.BatchProperties;
import org.springframework.batch.core.configuration.JobRegistry;
import org.springframework.batch.core.configuration.support.JdbcDefaultBatchConfiguration;
import org.springframework.batch.core.configuration.support.MapJobRegistry;
import org.springframework.batch.core.repository.ExecutionContextSerializer;
import org.springframework.batch.core.repository.dao.DefaultExecutionContextSerializer;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

import javax.sql.DataSource;
import java.io.ObjectInputFilter;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.regex.Pattern;

@Configuration
public class MetaDataBatchConfiguration extends JdbcDefaultBatchConfiguration {

    private static final Pattern CLASS_NAME = Pattern.compile("[A-Za-z_$][\\w$]*(\\.[A-Za-z_$][\\w$]*)*");

    private final DataSource metaDataDataSource;
    private final PlatformTransactionManager metaDataTransactionManager;
    private final BatchProperties batchProperties;

    public MetaDataBatchConfiguration(@Qualifier("metaDataDataSource") DataSource metaDataDataSource,
                                      @Qualifier("metaDataTransactionManager") PlatformTransactionManager metaDataTransactionManager,
                                      BatchProperties batchProperties) {
        this.metaDataDataSource = Objects.requireNonNull(metaDataDataSource, "metaDataDataSource");
        this.metaDataTransactionManager = Objects.requireNonNull(metaDataTransactionManager, "metaDataTransactionManager");
        this.batchProperties = Objects.requireNonNull(batchProperties, "batchProperties");
    }

    @Override
    protected DataSource getDataSource() {
        return metaDataDataSource;
    }

    @Override
    protected PlatformTransactionManager getTransactionManager() {
        return metaDataTransactionManager;
    }

    @Override
    protected ExecutionContextSerializer getExecutionContextSerializer() {
        return executionContextSerializer(batchProperties.getExecutionContextAllowedClasses());
    }

    static ExecutionContextSerializer executionContextSerializer(List<String> allowedClasses) {
        final DefaultExecutionContextSerializer serializer = new DefaultExecutionContextSerializer();
        serializer.setObjectInputFilter(ObjectInputFilter.Config.createFilter(serialFilterPattern(allowedClasses)));
        return serializer;
    }

    static String serialFilterPattern(List<String> allowedClasses) {
        final StringJoiner pattern = new StringJoiner(";");
        for (String allowedClass : allowedClasses) {
            final String className = allowedClass.trim();
            if (className.isEmpty()) {
                continue;
            }
            if (!CLASS_NAME.matcher(className).matches()) {
                throw new IllegalArgumentException("batch.execution-context.allowed-classes must be class names: " + className);
            }
            pattern.add(className);
        }
        pattern.add(DefaultExecutionContextSerializer.DEFAULT_FILTER_PATTERN);
        return pattern.toString();
    }

    /**
     * Spring Batch 6 no longer exposes the {@link JobRegistry} as a bean (the {@code jobOperator} keeps a private one).
     * Batch job launching and metadata cleanup look jobs up by name, so keep an explicit registry bean;
     * {@link MapJobRegistry} registers every {@code Job} bean itself once all singletons are instantiated.
     */
    @Bean
    public JobRegistry jobRegistry() {
        return new MapJobRegistry();
    }
}
