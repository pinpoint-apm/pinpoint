
## Prerequirements

Start MySQL.
```
$ docker run -d -p 3306:3306 -p 33060:33060 -e MYSQL_ALLOW_EMPTY_PASSWORD=1 -e MYSQL_DATABASE=test mysql:8.0.46
```

The tables and the procedures are created when the application starts.
Port 33060 is the X protocol port that `/mysql/xdev1` uses.

## Install
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot3/mysql-jdbc-plugin-testweb install -Dmaven.test.skip=true
```

## Run
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot3/mysql-jdbc-plugin-testweb spring-boot:start
```
You can then access here: http://localhost:18080/

The address is defined in `application.yml`. To use another address, pass it as an argument.
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot3/mysql-jdbc-plugin-testweb spring-boot:start -Dspring-boot.run.arguments="--mysql.url=\"jdbc:mysql://localhost:3306/test?serverTimezone=UTC&useSSL=false\" --mysql.xdev-url=\"mysqlx://localhost:33060/test?user=root&password=\""
```

## Stop
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot3/mysql-jdbc-plugin-testweb spring-boot:stop
```
