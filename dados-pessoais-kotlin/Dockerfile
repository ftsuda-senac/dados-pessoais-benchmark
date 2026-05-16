# ── Build stage ──────────────────────────────────────────────────────────────
FROM eclipse-temurin:25-jdk AS builder
WORKDIR /app

# Wrapper antes do código-fonte: esta camada é reusada enquanto o wrapper
# e os arquivos de build não mudarem, evitando re-download do Gradle e deps.
COPY gradlew .
COPY gradle/ gradle/
RUN sed -i 's/\r$//' gradlew && chmod +x gradlew

COPY build.gradle.kts settings.gradle.kts ./
RUN ./gradlew --no-daemon dependencies

COPY src/ src/
RUN ./gradlew --no-daemon -x test bootJar

# ── Runtime stage ─────────────────────────────────────────────────────────────
FROM eclipse-temurin:25-jdk AS runtime
WORKDIR /app

COPY --from=builder /app/build/libs/*.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
