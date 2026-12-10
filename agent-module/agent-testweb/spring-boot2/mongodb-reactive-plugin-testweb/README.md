
## Prerequirements

Start MongoDB.
```
$ docker run -d -p 27017:27017 mongo:7
```

## Install
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/mongodb-reactive-plugin-testweb install -Dmaven.test.skip=true
```

## Run
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/mongodb-reactive-plugin-testweb spring-boot:start
```
You can then access here: http://localhost:18080/

The address is defined in `application.yml`. To use another address, pass it as an argument.
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/mongodb-reactive-plugin-testweb spring-boot:start -Dspring-boot.run.arguments="--mongodb.uri=mongodb://localhost:27017"
```

## Stop
```
$ ./mvnw -pl agent-module/agent-testweb/spring-boot2/mongodb-reactive-plugin-testweb spring-boot:stop
```
