# Build context is the repository root (the API contract lives in contracts/).
FROM gradle:9.4.1-jdk21 AS build
WORKDIR /workspace
COPY contracts contracts
COPY backend backend
WORKDIR /workspace/backend
RUN gradle --no-daemon bootJar -x test

FROM eclipse-temurin:21-jre-jammy
RUN apt-get update && apt-get install -y --no-install-recommends curl ca-certificates \
  && rm -rf /var/lib/apt/lists/* \
  && useradd --system --uid 10001 --create-home appuser
WORKDIR /app
COPY --from=build /workspace/backend/build/libs/tripscout-backend-*-SNAPSHOT.jar /app/app.jar
RUN mkdir -p /app/data && chown -R appuser:appuser /app
USER appuser
ENV JAVA_OPTS="-XX:MaxRAMPercentage=60 -Djava.security.egd=file:/dev/./urandom" \
    SERVER_ADDRESS=0.0.0.0
EXPOSE 8080
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar \"$@\"", "--"]
