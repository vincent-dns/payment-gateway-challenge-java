FROM eclipse-temurin:17-jdk-jammy AS builder
WORKDIR /workspace

COPY gradlew build.gradle settings.gradle ./
COPY gradle/ gradle/
RUN chmod +x gradlew && ./gradlew --no-daemon --version

COPY config/ config/
COPY src/main/ src/main/
RUN ./gradlew --no-daemon bootJar

FROM eclipse-temurin:17-jre-jammy
WORKDIR /app
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --system gateway \
    && useradd --system --gid gateway --no-create-home gateway \
    && mkdir -p /app/logs \
    && chown gateway:gateway /app/logs

COPY --from=builder /workspace/build/libs/*.jar /app/app.jar
USER gateway
EXPOSE 8090
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
