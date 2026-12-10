# CommitWise backend — multi-stage build for Render (Docker web service).
#
# Render Free runs an ephemeral filesystem, so the runtime data directory
# is intentionally a throwaway /tmp path (COMMITWISE_DATA_DIR). Demo-mode
# data seeding is handled by a separate task; this image carries no data.
#
# Build stage: Java 25 JDK + the project's own Maven wrapper, so the build
# uses exactly the wrapper-pinned Maven version.

FROM eclipse-temurin:25-jdk AS build

WORKDIR /build

# Wrapper first: dependency layers cache separately from source changes.
COPY .mvn/ .mvn/
COPY mvnw mvnw.cmd pom.xml ./
# Source required by the build stage: without it, compile produces no
# classes and spring-boot repackage fails with "Unable to find main class".
COPY src/ src/
# Tests run on the CI/development machine, not inside the image build.
RUN chmod +x mvnw && ./mvnw -B clean package -DskipTests

# Runtime stage: Java 25 JRE only, no build tools, no source.
FROM eclipse-temurin:25-jre AS runtime

# Non-root runtime user; /tmp/commitwise-data stays writable by it.
RUN groupadd --system commitwise && useradd --system --gid commitwise commitwise

WORKDIR /app
COPY --from=build /build/target/commitwise-backend-*.jar /app/app.jar

# Render injects PORT (default 10000); Spring Boot reads SERVER_PORT and
# binds 0.0.0.0 by default. The data dir is a throwaway demo path — no
# .env, no account-key.bin, no local data/ is ever copied in (.dockerignore).
ENV SERVER_PORT=10000 \
    COMMITWISE_DATA_DIR=/tmp/commitwise-data

EXPOSE 10000

USER commitwise

# Render's documented contract: bind to $PORT. SERVER_PORT above covers the
# default; an explicit PORT override still wins because it overrides the
# same Spring property through relaxed binding at runtime.
ENTRYPOINT ["sh", "-c", "java -jar /app/app.jar --server.port=${PORT:-10000}"]
