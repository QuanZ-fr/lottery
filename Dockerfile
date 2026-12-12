# Build stage: compile and package the Spring Boot jar.
FROM maven:3.10.0-eclipse-temurin-27 AS build
WORKDIR /src
COPY pom.xml .
COPY lottery-domain/pom.xml lottery-domain/
COPY lottery-infrastructure/pom.xml lottery-infrastructure/
COPY lottery-application/pom.xml lottery-application/
COPY lottery-interfaces/pom.xml lottery-interfaces/
RUN mvn -B -q dependency:go-offline -DskipTests || true
COPY . .
RUN mvn -B -q package -DskipTests

# Runtime stage: JRE only, non-root user.
FROM eclipse-temurin:25-jre
RUN useradd --system --uid 1001 lottery
USER lottery
WORKDIR /app
COPY --from=build /src/lottery-interfaces/target/lottery.jar app.jar
ENV LOGGING_STRUCTURED_FORMAT_CONSOLE=ecs
# 8081: API; 8082: health probes and metrics, keep it internal.
EXPOSE 8081 8082
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
