
## Prerequirements

Start MariaDB.
```
$ docker run -d -p 3306:3306 -e MARIADB_ALLOW_EMPTY_ROOT_PASSWORD=1 -e MARIADB_DATABASE=test mariadb:10.6.27-ubi9
```

The tables and the procedure are created when the application starts.

## Install
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/mariadb-jdbc-plugin-testweb install -Dmaven.test.skip=true
```

## Run
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/mariadb-jdbc-plugin-testweb spring-boot:start
```
You can then access here: http://localhost:18080/

The address is defined in `application.yml`. To use another address, pass it as an argument.
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/mariadb-jdbc-plugin-testweb spring-boot:start -Dspring-boot.run.arguments="--mariadb.url=jdbc:mariadb://localhost:3306/test"
```

## Stop
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/mariadb-jdbc-plugin-testweb spring-boot:stop
```
