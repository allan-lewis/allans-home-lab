# watchman: build the Spring Boot jar with the Gradle wrapper, then run it in a
# distroless Java image as non-root.

FROM eclipse-temurin:25-jdk-noble AS builder

WORKDIR /app

# Wrapper and build files first, so the dependency download is cached.
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle ./gradle
RUN ./gradlew --no-daemon dependencies > /dev/null

COPY src ./src
RUN ./gradlew --no-daemon bootJar \
  && cp build/libs/watchman-*.jar /app/watchman.jar


FROM gcr.io/distroless/java25-debian13:nonroot AS runtime

WORKDIR /app

COPY --from=builder /app/watchman.jar /app/watchman.jar

EXPOSE 9204

ENTRYPOINT ["java", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/watchman.jar"]
