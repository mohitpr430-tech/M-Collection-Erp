# M COLLECTION ERP — backend image (multi-stage)
# Build:  docker build -t mcollection/erp-backend:1.0.0 -f backend/Dockerfile backend/
FROM eclipse-temurin:25-jre-alpine AS runtime
WORKDIR /app

# Non-root runtime user
RUN addgroup -S erp && adduser -S erp -G erp
USER erp

COPY target/erp-backend-1.0.0-SNAPSHOT.jar app.jar

ENV MC_DB_URL=jdbc:postgresql://postgres:5432/mcollection_erp \
    MC_DB_USER=erp \
    MC_DB_PASS=erp \
    MC_PORT=8080 \
    MC_MEDIA_DIR=/data/media \
    MC_CORS_ORIGINS=http://localhost:5173 \
    JAVA_OPTS="-XX:MaxRAMPercentage=70 -XX:+UseZGC"

EXPOSE 8080
VOLUME ["/data/media"]

HEALTHCHECK --interval=30s --timeout=5s --start-period=40s \
  CMD wget -qO- http://127.0.0.1:8080/actuator/health | grep -q '"status":"UP"'

ENTRYPOINT ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]
