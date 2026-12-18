# Quarkus JVM image, fast-jar layout. Run `mvn package` first: the build output is copied from target/quarkus-app.
FROM eclipse-temurin:25-jre
RUN groupadd --system acme && useradd --system --gid acme --no-create-home acme
WORKDIR /deployments
COPY --chown=acme:acme target/quarkus-app/lib/ lib/
COPY --chown=acme:acme target/quarkus-app/app/ app/
COPY --chown=acme:acme target/quarkus-app/quarkus/ quarkus/
COPY --chown=acme:acme target/quarkus-app/quarkus-run.jar quarkus-run.jar
EXPOSE 8070
USER acme
ENTRYPOINT ["java", "-jar", "quarkus-run.jar"]
