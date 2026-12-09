# Build stage: compile and package the Spring Boot jar.
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY lottery-common/pom.xml lottery-common/
COPY lottery-domain/pom.xml lottery-domain/
COPY lottery-infrastructure/pom.xml lottery-infrastructure/
COPY lottery-application/pom.xml lottery-application/
COPY lottery-interfaces/pom.xml lottery-interfaces/
RUN mvn -B -q dependency:go-offline -DskipTests || true
COPY . .
RUN mvn -B -q package -DskipTests

# Runtime stage: JRE only, non-root user.
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 1001 lottery
USER lottery
WORKDIR /app
COPY --from=build /src/lottery-interfaces/target/lottery.jar app.jar
EXPOSE 8081
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
