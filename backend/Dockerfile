# DriVIND backend image (used by deploy/docker-compose.yml).
# Stage 1 builds the jar with the Maven wrapper; stage 2 runs it on a small Java 21 runtime.

FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
# Strip Windows line endings in case the repository was checked out on Windows.
RUN sed -i 's/\x0D$//' mvnw && chmod +x mvnw && ./mvnw -q -B dependency:go-offline
COPY src src
# Tests run in development and CI (they need Docker for Testcontainers), not inside this build.
RUN ./mvnw -q -B package -DskipTests && cp target/*.jar /app.jar

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 drivind
USER drivind
WORKDIR /app
COPY --from=build /app.jar app.jar
EXPOSE 8081
# Use up to 60% of the container's memory for the Java heap; leave the rest for the JVM itself.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+ExitOnOutOfMemoryError"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
