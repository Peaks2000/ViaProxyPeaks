FROM eclipse-temurin:25-jre-alpine
WORKDIR /app/run
ARG VIAPROXYPEAKS_VERSION=1.0.0
COPY /build/libs/ViaProxyPeaks-${VIAPROXYPEAKS_VERSION}.jar /app/ViaProxy.jar
ENTRYPOINT ["java", "-jar", "/app/ViaProxy.jar", "config", "viaproxy.yml"]
