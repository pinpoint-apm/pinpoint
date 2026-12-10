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
public class Db2Schema implements InitializingBean {

    private static final String TABLE_NAME = "EMPLS";
    private static final String CREATE_TABLE = "CREATE TABLE EMPLS (Dept_ID INT, E_Name VARCHAR(20), EMP_ID INT, Birth INT)";
    private static final String[] INSERTS = {
            "INSERT INTO EMPLS VALUES(10, 'Jack', 0012, 1983)",
            "INSERT INTO EMPLS VALUES(10, 'Lily', 0015, 1990)",
            "INSERT INTO EMPLS VALUES(20, 'Tom', 0019, 1983)",
            "INSERT INTO EMPLS VALUES(20, 'Bob', 0022, 1976)",
            "INSERT INTO EMPLS VALUES(20, 'Frank', 0004, 1983)",
            "INSERT INTO EMPLS VALUES(20, 'Tom', 0014, 1985)",
            "INSERT INTO EMPLS VALUES(30, 'Jerry', 0028, 1991)",
            "INSERT INTO EMPLS VALUES(30, 'Chris', 0021, 1981)",
            "INSERT INTO EMPLS VALUES(30, 'Jill', 0002, 1984)",
            "INSERT INTO EMPLS VALUES(30, 'Jerry', 0031, 1984)",
            "INSERT INTO EMPLS VALUES(30, 'Allan', 0006, 1995)",
    };

    private final Logger logger = LogManager.getLogger(this.getClass());

    @Value("${db2.url}")
    private String url;
    @Value("${db2.username}")
    private String username;
    @Value("${db2.password}")
    private String password;

    @Override
    public void afterPropertiesSet() {
        try (Connection connection = DriverManager.getConnection(url, username, password);
             Statement statement = connection.createStatement()) {
            if (!hasTable(connection)) {
                statement.execute(CREATE_TABLE);
                for (String insert : INSERTS) {
                    statement.execute(insert);
                }
            }
            logger.info("Schema is ready. url={}", url);
        } catch (SQLException e) {
            logger.warn("Failed to create the schema. url={}", url, e);
        }
    }

    private boolean hasTable(Connection connection) throws SQLException {
        try (ResultSet resultSet = connection.getMetaData().getTables(null, null, TABLE_NAME, null)) {
            return resultSet.next();
        }
    }
}
