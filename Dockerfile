# Layered image of the demo shop. The jar is built on the host first (scripts/deploy-local.sh), so the image build
# only copies layers: dependencies stay cached, only the application layer changes per commit.
# syntax=docker/dockerfile:1

FROM eclipse-temurin:21-jre AS extract
WORKDIR /x
COPY shop/target/krosera-demo-shop.jar app.jar
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination extracted

FROM eclipse-temurin:21-jre
ARG REVISION=unknown
LABEL com.egabyte.testenv=true \
      org.opencontainers.image.revision="${REVISION}" \
      org.opencontainers.image.title="ega-test-krs-demo-shop"
WORKDIR /app
COPY --from=extract /x/extracted/dependencies/ ./
COPY --from=extract /x/extracted/spring-boot-loader/ ./
COPY --from=extract /x/extracted/snapshot-dependencies/ ./
COPY --from=extract /x/extracted/application/ ./
# -OmitStackTraceInFastThrow: a long-running JVM otherwise logs repeated hot-path NPEs without frames (EGA-8469).
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60.0 -XX:-OmitStackTraceInFastThrow"
EXPOSE 18450
HEALTHCHECK --interval=10s --timeout=5s --start-period=30s --retries=12 \
    CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/18450 && printf "GET /actuator/health HTTP/1.0\r\n\r\n" >&3 && grep -q "\"UP\"" <&3' || exit 1
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
