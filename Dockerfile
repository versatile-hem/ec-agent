# Tamqor API (Spring Boot). Build context is the repository root.
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src src
RUN mvn -q -B -DskipTests package

FROM eclipse-temurin:17-jre
RUN useradd --system --create-home --shell /usr/sbin/nologin tamqor
WORKDIR /app
COPY --from=build /src/target/ec-agent-0.0.1-SNAPSHOT.jar /app/app.jar
USER tamqor
ENV SPRING_PROFILES_ACTIVE=cloud \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -Duser.timezone=Asia/Kolkata"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
