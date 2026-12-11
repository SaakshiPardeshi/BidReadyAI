# Multi-stage Dockerfile for BidReady AI (Java 25 + Spring Boot 4.2 + Vaadin 25 + Tess4J OCR)

FROM eclipse-temurin:25-jdk-jammy AS builder
WORKDIR /build

COPY mvnw mvnw.cmd pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw dependency:go-offline -B

COPY src src
RUN ./mvnw package -Pproduction -DskipTests -B

FROM eclipse-temurin:25-jre-jammy AS runtime
WORKDIR /app

RUN apt-get update && apt-get install -y --no-install-recommends \
        tesseract-ocr \
        tesseract-ocr-eng \
        curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system bidready \
    && useradd --system --gid bidready --create-home bidready

COPY --from=builder /build/target/*.jar app.jar
RUN mkdir -p /app/vault-storage && chown -R bidready:bidready /app

USER bidready
EXPOSE 8080

ENV APP_STORAGE_ROOT=/app/vault-storage \
    TESSDATA_PREFIX=/usr/share/tesseract-ocr/5/tessdata

HEALTHCHECK --interval=15s --timeout=5s --start-period=45s --retries=5 \
    CMD curl -fsS http://localhost:8080/actuator/health || exit 1

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
