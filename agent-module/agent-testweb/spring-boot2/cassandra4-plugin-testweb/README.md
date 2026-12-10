
## Prerequirements

Start Cassandra.
```
$ docker run -d -p 9042:9042 cassandra:3.11.19
```

Call `/init` first. It creates the keyspace and the table.

## Install
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/cassandra4-plugin-testweb install -Dmaven.test.skip=true
```

## Run
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/cassandra4-plugin-testweb spring-boot:start
```
You can then access here: http://localhost:18080/

The address is defined in `application.yml`. To use another address, pass it as an argument.
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/cassandra4-plugin-testweb spring-boot:start -Dspring-boot.run.arguments="--cassandra.host=localhost --cassandra.port=9042"
```

## Stop
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/cassandra4-plugin-testweb spring-boot:stop
```
