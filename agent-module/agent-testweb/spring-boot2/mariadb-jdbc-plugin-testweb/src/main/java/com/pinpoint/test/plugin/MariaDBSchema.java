package com.pinpoint.test.plugin;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Creates the tables and procedures that the endpoints use, when they are missing.
 */
@Component
public class MariaDBSchema implements InitializingBean {

    private static final String CREATE_TABLE = "CREATE TABLE IF NOT EXISTS playground (id int(5) NOT NULL, name varchar(50) DEFAULT NULL)";
    private static final String COUNT = "SELECT count(1) FROM playground";
    private static final String[] INSERTS = {
            "INSERT INTO playground VALUES (1, 'ONE')",
            "INSERT INTO playground VALUES (2, 'TWO')",
            "INSERT INTO playground VALUES (3, 'THREE')",
    };
    private static final String DROP_PROCEDURE = "DROP PROCEDURE IF EXISTS getPlaygroundByName";
    private static final String CREATE_PROCEDURE = "CREATE PROCEDURE getPlaygroundByName (IN inputParamName VARCHAR(50), OUT outputParamCount INT) "
            + "BEGIN "
            + "SELECT count(*) INTO outputParamCount FROM playground; "
            + "SELECT id, name FROM playground WHERE name = inputParamName ORDER BY id ASC; "
            + "END";

    private final Logger logger = LogManager.getLogger(this.getClass());

    @Value("${mariadb.url}")
    private String url;
    @Value("${mariadb.username}")
    private String username;
    @Value("${mariadb.password}")
    private String password;

    @Override
    public void afterPropertiesSet() {
        try (Connection connection = DriverManager.getConnection(url, username, password);
             Statement statement = connection.createStatement()) {
            statement.execute(CREATE_TABLE);
            if (isEmpty(statement)) {
                for (String insert : INSERTS) {
                    statement.execute(insert);
                }
            }
            statement.execute(DROP_PROCEDURE);
            statement.execute(CREATE_PROCEDURE);
            logger.info("Schema is ready. url={}", url);
        } catch (SQLException e) {
            logger.warn("Failed to create the schema. url={}", url, e);
        }
    }

    private boolean isEmpty(Statement statement) throws SQLException {
        try (ResultSet resultSet = statement.executeQuery(COUNT)) {
            return resultSet.next() && resultSet.getInt(1) == 0;
        }
    }
}
