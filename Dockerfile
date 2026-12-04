FROM maven:3.9.12-eclipse-temurin-21-alpine@sha256:65353f527c86cb23187c8233475713e15067e8d36220d18863c379680698fe85 AS builder
WORKDIR /app

COPY pom.xml .
COPY .mvn .mvn
COPY mvnw .
RUN chmod +x mvnw && ./mvnw dependency:go-offline -B

COPY src src
COPY tests tests
RUN ./mvnw clean package -DskipTests -B

FROM eclipse-temurin:21-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70
WORKDIR /app

RUN addgroup -S yubi && adduser -S yubi -G yubi
COPY --from=builder /app/target/fixed-income-engine-1.0.0.jar app.jar
COPY sample-data sample-data

USER yubi
EXPOSE 8080

ENTRYPOINT ["java", "-XX:+UseG1GC", "-Xms256m", "-Xmx512m", "-jar", "app.jar"]
