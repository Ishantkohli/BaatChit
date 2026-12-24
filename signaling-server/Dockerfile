FROM gradle:8.13-jdk21 AS builder
WORKDIR /build
COPY settings.gradle.kts build.gradle.kts ./
COPY src ./src
RUN gradle installDist --no-daemon

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S digichat && adduser -S digichat -G digichat
WORKDIR /app
COPY --from=builder /build/build/install/digichat-signaling-server ./
USER digichat
ENV SIGNALING_HOST=0.0.0.0
ENV SIGNALING_PORT=8443
EXPOSE 8443
ENTRYPOINT ["./bin/digichat-signaling-server"]
