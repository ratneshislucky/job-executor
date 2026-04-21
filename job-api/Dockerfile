FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY common/pom.xml common/
COPY job-api/pom.xml job-api/
COPY job-worker/pom.xml job-worker/
COPY reconciler/pom.xml reconciler/
RUN mvn dependency:go-offline -pl common,job-api -am
COPY common/src common/src
COPY job-api/src job-api/src
RUN mvn package -pl common,job-api -am -DskipTests

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /app/job-api/target/*.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
