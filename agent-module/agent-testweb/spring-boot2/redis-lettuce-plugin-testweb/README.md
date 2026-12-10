
## Prerequirements

Start Redis.
```
$ docker run -d -p 6379:6379 redis:7
```

## Install
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/redis-lettuce-plugin-testweb install -Dmaven.test.skip=true
```

## Run
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/redis-lettuce-plugin-testweb spring-boot:start
```
You can then access here: http://localhost:18080/

The address is defined in `application.yml`. To use another address, pass it as an argument.
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/redis-lettuce-plugin-testweb spring-boot:start -Dspring-boot.run.arguments="--spring.redis.host=localhost --spring.redis.port=6379"
```

## Stop
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/redis-lettuce-plugin-testweb spring-boot:stop
```
