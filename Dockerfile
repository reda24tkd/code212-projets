FROM eclipse-temurin:17-jre
WORKDIR /app
ARG GIT_COMMIT
ARG BUILD_NUMBER
LABEL org.opencontainers.image.revision=$GIT_COMMIT org.code212.build=$BUILD_NUMBER
COPY target/code212-projets-1.0.0.jar /app/code212-projets.jar
ENV BIND_ADDRESS=0.0.0.0 PORT=8080
EXPOSE 8080
USER 10001
ENTRYPOINT ["java","-jar","/app/code212-projets.jar"]
