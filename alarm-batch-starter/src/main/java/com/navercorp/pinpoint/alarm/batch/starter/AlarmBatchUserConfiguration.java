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
package com.navercorp.pinpoint.alarm.batch.starter;

import com.navercorp.pinpoint.mybatis.MyBatisConfigurationCustomizer;
import com.navercorp.pinpoint.user.UserModule;
import com.navercorp.pinpoint.user.dao.mysql.UserMyBatisTypeAliases;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.SqlSessionFactoryBean;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.beans.factory.FactoryBean;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.Resource;

import javax.sql.DataSource;

/**
 * The user module, through which the email sender reads the addresses of a user group.
 *
 * <p>Imported by {@link AlarmBatchApp} rather than by {@link AlarmBatchJobConfiguration}, so that
 * a deployable that reuses {@link AlarmBatchJobConfiguration} with its own user group service does
 * not get a second one.
 */
@org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
@Import(UserModule.class)
public class AlarmBatchUserConfiguration {

    @Bean
    public FactoryBean<SqlSessionFactory> userSqlSessionFactory(
            @Qualifier("myBatisConfigurationCustomizer") MyBatisConfigurationCustomizer customizer,
            @Qualifier("dataSource") DataSource dataSource,
            @Value("classpath:mapper/UserGroupMapper.xml") Resource userGroupMapper,
            @Value("classpath:mapper/UserMapper.xml") Resource userMapper) {
        SqlSessionFactoryBean sessionFactoryBean = new SqlSessionFactoryBean();
        sessionFactoryBean.setDataSource(dataSource);
        sessionFactoryBean.setMapperLocations(userGroupMapper, userMapper);

        Configuration config = new Configuration();
        customizer.customize(config);
        UserMyBatisTypeAliases.register(config.getTypeAliasRegistry());

        sessionFactoryBean.setConfiguration(config);
        sessionFactoryBean.setFailFast(true);
        return sessionFactoryBean;
    }

    // The name the user daos qualify on.
    @Bean
    public SqlSessionTemplate sqlSessionTemplate(
            @Qualifier("userSqlSessionFactory") SqlSessionFactory sessionFactory) {
        return new SqlSessionTemplate(sessionFactory);
    }
}
