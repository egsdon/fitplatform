# syntax=docker/dockerfile:1
# The backend as one container, built from source. From the repository root:
#   docker build -f backend/Dockerfile -t fitplatform-backend .
# Run it with its settings as environment variables (names and notes in infra/.env.example), e.g.:
#   docker run --env-file infra/.env -p 8080:8080 -v fitplatform-data:/app/data fitplatform-backend
# It needs PostgreSQL (DB_URL). Health: GET /actuator/health.
# With --target prebuilt it compiles nothing and takes infra/server/dist/backend.jar instead: for servers too small to
# build on (infra/server/push.sh).

FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY . .
# Only the backend and the contracts are compiled; the mobile modules are read but need no Android SDK.
RUN --mount=type=cache,target=/root/.gradle \
    chmod +x gradlew && ./gradlew :backend:bootJar --no-daemon --console=plain

FROM eclipse-temurin:21-jre AS base
RUN useradd --system --uid 10001 --home-dir /app fitplatform \
    && mkdir -p /app/data /app/weather \
    && chown fitplatform /app/data /app/weather
WORKDIR /app
USER fitplatform
# Original FIT files, when STORAGE_TYPE is local (the default): mount a volume here so they outlive the
# container. With more than one server, use S3 storage instead.
ENV STORAGE_DIR=/app/data/blobs
VOLUME /app/data
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]

FROM base AS prebuilt
COPY infra/server/dist/backend.jar app.jar

# The default: built from source.
FROM base AS runtime
COPY --from=build /src/backend/build/libs/backend.jar app.jar
