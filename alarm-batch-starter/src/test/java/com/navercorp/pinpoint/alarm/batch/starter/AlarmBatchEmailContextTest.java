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

import com.navercorp.pinpoint.alarm.batch.dao.UserGroupEmailDao;
import com.navercorp.pinpoint.alarm.batch.sender.DefaultEmailDispatcher;
import com.navercorp.pinpoint.alarm.evaluation.MetricQueryResult;
import com.navercorp.pinpoint.alarm.evaluation.MetricQueryService;
import com.navercorp.pinpoint.alarm.sender.EmailAlarmSender;
import com.navercorp.pinpoint.alarm.vo.AlarmCondition;
import com.navercorp.pinpoint.alarm.vo.AlarmDataSource;
import com.navercorp.pinpoint.alarm.vo.AlarmFilter;
import com.navercorp.pinpoint.alarm.vo.AlarmMetricDefinition;
import com.navercorp.pinpoint.alarm.vo.AlarmRuleV2;
import com.navercorp.pinpoint.alarm.vo.AlarmState;
import com.navercorp.pinpoint.datasource.MainDataSourcePropertySource;
import com.navercorp.pinpoint.user.service.UserGroupService;
import jakarta.mail.Message;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalMatchers.aryEq;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * That the email sender is wired in the process that actually runs it.
 *
 * <p>{@code alarm.email.sender} used to be the one setting this deployable could not start
 * with: the sender asked the context for a {@code UserGroupService}, which belongs to the user
 * module the web loads, and this process does not. Boot failed with a missing bean before it
 * reached the setting's own effect, so no installation could send alarm email at all.
 *
 * <p>The context is booted the way {@link AlarmBatchAppContextTest} boots it, with the mail
 * transport pointed at an address nothing listens on: nothing is sent here, and a context that
 * needed a relay to build its beans would make this a test of one.
 */
@SpringBootTest(classes = {MainDataSourcePropertySource.class, AlarmBatchJobConfiguration.class,
        AlarmBatchEmailContextTest.OneDataSource.class})
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "pinpoint.profiles.active=local",
        "spring.batch.jdbc.initialize-schema=always",
        "spring.datasource.hikari.jdbc-url=jdbc:h2:mem:alarm-email;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.hikari.username=sa",
        "spring.datasource.hikari.password=",
        "spring.datasource.hikari.driver-class-name=org.h2.Driver",
        "spring.meta-datasource.hikari.jdbc-url=jdbc:h2:mem:alarm-email-meta;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.meta-datasource.hikari.username=sa",
        "spring.meta-datasource.hikari.password=",
        "spring.meta-datasource.hikari.driver-class-name=org.h2.Driver",
        "alarm.email.sender=alarm@pinpoint.example",
        "spring.mail.host=127.0.0.1",
        "spring.mail.port=3025"
})
class AlarmBatchEmailContextTest {

    @Autowired
    private EmailAlarmSender emailAlarmSender;

    @Autowired
    private UserGroupEmailDao userGroupEmailDao;

    @Autowired
    private ApplicationContext context;

    @Autowired
    @Qualifier("dataSource")
    private DataSource dataSource;

    // The deployable ships no user module; a group is read through the query in alarm-batch
    // instead. Asserted rather than assumed, because adding the module would quietly move
    // email recipients onto a different code path than the one this test covers.
    @Test
    void noUserGroupServiceIsInstalledAndTheEmailSenderIsStillBuilt() {
        assertEquals(0, context.getBeanNamesForType(UserGroupService.class).length,
                "this deployable is expected to run without the user module");
        assertNotNull(emailAlarmSender);
        assertNotNull(userGroupEmailDao);
    }

    @Test
    void aGroupResolvesToTheAddressesOfItsMembers() throws SQLException {
        execute("INSERT INTO puser (user_id, email) VALUES ('member-1', 'one@pinpoint.example')",
                "INSERT INTO puser (user_id, email) VALUES ('member-2', 'two@pinpoint.example')",
                "INSERT INTO puser (user_id, email) VALUES ('outsider', 'outsider@pinpoint.example')",
                "INSERT INTO user_group_member (user_group_id, member_id) VALUES ('group-a', 'member-1')",
                "INSERT INTO user_group_member (user_group_id, member_id) VALUES ('group-a', 'member-2')");

        List<String> emails = userGroupEmailDao.selectEmailOfMember("group-a");

        assertEquals(List.of("one@pinpoint.example", "two@pinpoint.example"), emails.stream().sorted().toList());
        // A group nobody belongs to is not an error here: the sender logs the delivery with no
        // recipient and records it against the alarm, so an empty list is what it must see.
        assertFalse(userGroupEmailDao.selectEmailOfMember("group-b").iterator().hasNext());
    }

    // puser.email is nullable and the user form treats it as optional, so a group can hold a
    // member without an address. The lookup hands that member over as a null entry, and the
    // send still has to reach everyone else in the group.
    @Test
    void aMemberWithoutAnAddressDoesNotKeepTheOthersFromBeingMailed() throws Exception {
        execute("INSERT INTO puser (user_id, email) VALUES ('member-1', 'one@pinpoint.example')",
                "INSERT INTO puser (user_id) VALUES ('member-2')",
                "INSERT INTO user_group_member (user_group_id, member_id) VALUES ('group-a', 'member-1')",
                "INSERT INTO user_group_member (user_group_id, member_id) VALUES ('group-a', 'member-2')");

        List<String> emails = userGroupEmailDao.selectEmailOfMember("group-a");
        assertTrue(emails.stream().anyMatch(email -> email == null),
                "the member without an address is expected to come back as null: " + emails);

        JavaMailSender mailSender = mock(JavaMailSender.class);
        MimeMessage message = mock(MimeMessage.class);
        when(mailSender.createMimeMessage()).thenReturn(message);

        new DefaultEmailDispatcher(mailSender, "alarm@pinpoint.example").send(emails, "subject", "body");

        verify(message).setRecipients(eq(Message.RecipientType.TO),
                aryEq(new InternetAddress[]{new InternetAddress("one@pinpoint.example")}));
    }

    /**
     * Only the two columns the query reads, which is all this process needs of a schema the
     * web owns. The shipped DDL is MySQL, and its index statements do not parse here.
     */
    @BeforeEach
    void createUserTables() throws SQLException {
        execute("CREATE TABLE IF NOT EXISTS puser ("
                        + "number INT AUTO_INCREMENT PRIMARY KEY, user_id VARCHAR(30) NOT NULL, email VARCHAR(100))",
                "CREATE TABLE IF NOT EXISTS user_group_member ("
                        + "number INT AUTO_INCREMENT PRIMARY KEY, user_group_id VARCHAR(30) NOT NULL,"
                        + " member_id VARCHAR(30) NOT NULL)",
                "DELETE FROM puser",
                "DELETE FROM user_group_member");
    }

    private void execute(String... statements) throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            for (String sql : statements) {
                statement.execute(sql);
            }
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class OneDataSource {

        @Bean
        MetricQueryService stubMetricQueryService() {
            return new MetricQueryService() {
                @Override
                public AlarmDataSource getDataSource() {
                    return new AlarmDataSource() {
                        @Override
                        public String name() {
                            return "STUB";
                        }

                        @Override
                        public String label() {
                            return "Stub";
                        }

                        @Override
                        public String category() {
                            return AlarmDataSource.APM_CATEGORY;
                        }

                        @Override
                        public List<String> filterKeys() {
                            return List.of();
                        }

                        @Override
                        public List<AlarmMetricDefinition> metrics() {
                            return List.of();
                        }
                    };
                }

                @Override
                public MetricQueryResult query(AlarmRuleV2 rule, List<AlarmCondition> conditions,
                                               List<AlarmFilter> filters, AlarmState state) {
                    return MetricQueryResult.empty();
                }
            };
        }
    }
}
