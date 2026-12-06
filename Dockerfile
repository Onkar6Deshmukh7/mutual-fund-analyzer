# syntax=docker/dockerfile:1
FROM node:22-alpine AS frontend
WORKDIR /ui
COPY frontend/package*.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-fund --no-audit
COPY frontend/ ./
RUN npm run build

FROM gradle:8.14.3-jdk21 AS backend
WORKDIR /app
COPY build.gradle settings.gradle ./
COPY src ./src
COPY --from=frontend /ui/dist ./src/main/resources/static
RUN --mount=type=cache,target=/home/gradle/.gradle gradle --no-daemon bootJar

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S folio && adduser -S folio -G folio
WORKDIR /app
COPY --from=backend --chown=folio:folio /app/build/libs/mutual-fund-analyzer.jar ./app.jar
USER folio
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 CMD wget -q --spider http://127.0.0.1:${PORT:-8080}/actuator/health || exit 1
ENTRYPOINT ["java","-XX:MaxRAMPercentage=60","-XX:+ExitOnOutOfMemoryError","-jar","app.jar"]
