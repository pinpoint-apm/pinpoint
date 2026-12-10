package com.pinpoint.test.plugin;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Creates the tables and procedures that the endpoints use, when they are missing.
 */
@Component
public class MysqlDBSchema implements InitializingBean {

    private static final String[] STATEMENTS = {
            "CREATE TABLE IF NOT EXISTS member (id varchar(11) not null primary key, name varchar(20) not null, joined date null)",
            "CREATE TABLE IF NOT EXISTS test (id int auto_increment primary key, name varchar(20) not null, age int not null)",
            "DROP PROCEDURE IF EXISTS concatCharacters",
            "CREATE PROCEDURE concatCharacters(IN a char, IN b char, OUT c char(2)) "
                    + "BEGIN "
                    + "SET c = CONCAT(a, b); "
                    + "END",
            "DROP PROCEDURE IF EXISTS swapAndGetSum",
            "CREATE PROCEDURE swapAndGetSum(INOUT a int, INOUT b int) "
                    + "BEGIN "
                    + "DECLARE temp INT; "
                    + "SET temp = a; "
                    + "SET a = b; "
                    + "SET b = temp; "
                    + "SELECT temp + a; "
                    + "END",
    };

    private final Logger logger = LogManager.getLogger(this.getClass());

    @Value("${mysql.url}")
    private String url;
    @Value("${mysql.username}")
    private String username;
    @Value("${mysql.password}")
    private String password;

    @Override
    public void afterPropertiesSet() {
        try (Connection connection = DriverManager.getConnection(url, username, password);
             Statement statement = connection.createStatement()) {
            for (String sql : STATEMENTS) {
                statement.execute(sql);
            }
            logger.info("Schema is ready. url={}", url);
        } catch (SQLException e) {
            logger.warn("Failed to create the schema. url={}", url, e);
        }
    }
}
