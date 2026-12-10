
## Prerequirements

Start Db2.
```
$ docker run -d --privileged -p 50000:50000 -e LICENSE=accept -e DB2INST1_PASSWORD=db2password -e DBNAME=test ibmcom/db2:11.5.0.0a
```

Db2 takes a few minutes to start. Wait for `Setup has completed` in the container log.
The table is created when the application starts.

## Install
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/db2-jdbc-plugin-testweb install -Dmaven.test.skip=true
```

## Run
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/db2-jdbc-plugin-testweb spring-boot:start
```
You can then access here: http://localhost:18080/

The address is defined in `application.yml`. To use another address, pass it as an argument.
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/db2-jdbc-plugin-testweb spring-boot:start -Dspring-boot.run.arguments="--db2.url=jdbc:db2://localhost:50000/test"
```

## Stop
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/db2-jdbc-plugin-testweb spring-boot:stop
```
