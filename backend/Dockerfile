# syntax=docker/dockerfile:1
FROM eclipse-temurin:21-jdk-jammy@sha256:d8f38a1b0dd10ea48bfdd161614157d29ef6154ca86371446dcd54cadcda8faf AS build
WORKDIR /workspace
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
# Docker packaging is downstream of CI tests; no Docker socket is mounted into this build.
RUN --mount=type=cache,target=/root/.m2 sh ./mvnw -B -Dmaven.test.skip=true dependency:go-offline
COPY src/main/ src/main/
COPY tools/HealthCheck.java tools/HealthCheck.java
RUN --mount=type=cache,target=/root/.m2 sh ./mvnw -B -Dmaven.test.skip=true package \
    && javac --release 21 -d /workspace/health tools/HealthCheck.java

FROM eclipse-temurin:21-jre-jammy@sha256:a1f290685211bdddc1bae17d9de360807e6e2c21db84111d9420416786905e9c AS runtime
RUN groupadd --gid 10001 lumora && useradd --uid 10001 --gid 10001 --no-create-home --shell /usr/sbin/nologin lumora
WORKDIR /app
COPY --from=build --chown=10001:10001 /workspace/target/*.jar /app/app.jar
COPY --from=build --chown=10001:10001 /workspace/health/ /app/health/
USER 10001:10001
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=8s --start-period=60s --retries=5 \
    CMD ["java", "-Xms8m", "-Xmx32m", "-cp", "/app/health", "HealthCheck"]
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "/app/app.jar"]
