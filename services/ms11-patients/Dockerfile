# MS-11 Patient Registry. The jar is built before (./gradlew :services:ms11-patients:bootJar)
FROM eclipse-temurin:21-jre-alpine

RUN addgroup -S meditrack && adduser -S -G meditrack -H meditrack
WORKDIR /app
COPY build/libs/ms11-patients-0.1.0-SNAPSHOT.jar app.jar

USER meditrack
EXPOSE 8091
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+ExitOnOutOfMemoryError"

HEALTHCHECK --interval=15s --timeout=5s --start-period=90s --retries=5 \
    CMD wget -q -O /dev/null http://127.0.0.1:8091/actuator/health || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
