# ── Build stage ──────────────────────────────────────────────────────────────
FROM eclipse-temurin:25-jdk AS builder
WORKDIR /app

COPY mvnw .
COPY .mvn/ .mvn/
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw

COPY pom.xml ./
RUN ./mvnw --no-transfer-progress dependency:go-offline

COPY src/ src/
RUN ./mvnw --no-transfer-progress -DskipTests package

# ── Runtime stage ─────────────────────────────────────────────────────────────
# Quarkus fast-jar layout: target/quarkus-app/ with quarkus-run.jar as entry point.
FROM eclipse-temurin:25-jdk AS runtime
WORKDIR /deployments

COPY --from=builder /app/target/quarkus-app/ ./

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "quarkus-run.jar"]
