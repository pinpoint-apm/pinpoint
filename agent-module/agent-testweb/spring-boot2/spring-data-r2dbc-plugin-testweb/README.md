
## Prerequirements

Start MySQL.
```
$ docker run -d -p 3306:3306 -p 33060:33060 -e MYSQL_ALLOW_EMPTY_PASSWORD=1 -e MYSQL_DATABASE=test mysql:8.0.46
```

The endpoints use MySQL. The table is created when the application starts.
The other databases (`r2dbc.mariadb`, `r2dbc.mssql`, `r2dbc.oracle`, `r2dbc.postgresql`, `r2dbc.jasync-mysql`) are configured in `application.yml`.

## Install
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/spring-data-r2dbc-plugin-testweb install -Dmaven.test.skip=true
```

## Run
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/spring-data-r2dbc-plugin-testweb spring-boot:start
```
You can then access here: http://localhost:18080/

The address is defined in `application.yml`. To use another address, pass it as an argument.
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/spring-data-r2dbc-plugin-testweb spring-boot:start -Dspring-boot.run.arguments="--r2dbc.mysql.host=localhost --r2dbc.mysql.port=3306"
```

## Stop
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/spring-data-r2dbc-plugin-testweb spring-boot:stop
```
