FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY common/pom.xml common/
COPY job-api/pom.xml job-api/
COPY job-worker/pom.xml job-worker/
COPY reconciler/pom.xml reconciler/
RUN mvn dependency:go-offline -pl common,reconciler -am
COPY common/src common/src
COPY reconciler/src reconciler/src
RUN mvn package -pl common,reconciler -am -DskipTests

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /app/reconciler/target/*.jar app.jar
ENTRYPOINT ["java", "-jar", "app.jar"]
