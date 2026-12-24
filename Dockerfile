FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY . .
ARG MODULE
RUN mvn -B -ntp -pl "$MODULE" -am package && cp "$MODULE"/target/*.jar /app.jar
FROM eclipse-temurin:21-jre
COPY --from=build /app.jar /app.jar
USER 10001
ENTRYPOINT ["java","-jar","/app.jar"]
