FROM maven:3.9.11-eclipse-temurin-17 AS build
WORKDIR /workspace
COPY services/spring-ai/pom.xml services/spring-ai/pom.xml
RUN mvn -B -ntp -f services/spring-ai/pom.xml dependency:go-offline
COPY services/spring-ai/src services/spring-ai/src
COPY src/main/resources/static/af/ia src/main/resources/static/af/ia
COPY src/main/resources/static/af/site.css src/main/resources/static/af/site.js src/main/resources/static/af/
RUN mvn -B -ntp -f services/spring-ai/pom.xml -DskipTests package

FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
RUN addgroup -S skillpath && adduser -S -G skillpath skillpath && mkdir /app/data && chown skillpath:skillpath /app/data
COPY --from=build /workspace/services/spring-ai/target/spring-ai-1.0.0-SNAPSHOT.jar /app/service.jar
ENV AF_IA_BIND=0.0.0.0
USER skillpath
EXPOSE 8081
HEALTHCHECK --interval=20s --timeout=3s --start-period=30s \
  CMD wget -q -O /dev/null "http://127.0.0.1:${AF_IA_PORT:-8081}/actuator/health/readiness" || exit 1
ENTRYPOINT ["java", "-jar", "/app/service.jar"]
