# TripDump (AI group trip planner) on Fly.io: Spring Boot jar, H2 database on a volume.

# 1. Build the jar
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY TripDump/ ./
RUN chmod +x gradlew && ./gradlew --no-daemon bootJar -x test

# 2. Run it
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /src/build/libs/demo-0.0.1-SNAPSHOT.jar app.jar
# The H2 database is written to /app/data (the Fly volume).
RUN mkdir -p /app/data
ENV SERVER_ADDRESS=0.0.0.0 PORT=8080
EXPOSE 8080
CMD ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
