# ── Build stage ──────────────────────────────────────────────────────────────
FROM eclipse-temurin:25-jdk AS builder
WORKDIR /app

# Perfis Spring a ativar no AOT (ex: r2dbc). Vazio = perfil padrão (JPA).
ARG PROFILES

# Wrapper antes do código-fonte: esta camada é reusada enquanto o wrapper
# e os arquivos de build não mudarem, evitando re-download do Maven e deps.
COPY mvnw .
COPY .mvn/ .mvn/
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw

COPY pom.xml ./
RUN ./mvnw --no-transfer-progress dependency:go-offline

COPY src/ src/
RUN ./mvnw --no-transfer-progress -DskipTests package \
    ${PROFILES:+-Dspring.profiles.active=${PROFILES}}

# ── Runtime stage ─────────────────────────────────────────────────────────────
FROM eclipse-temurin:25-jdk AS runtime
WORKDIR /app

COPY --from=builder /app/target/*.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
