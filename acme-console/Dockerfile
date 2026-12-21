# Quarkus JVM image, fast-jar layout. Run `mvn package` first: the build output is copied from target/quarkus-app.
FROM registry.access.redhat.com/ubi9/openjdk-25-runtime:1.24
WORKDIR /deployments
COPY --chown=185 target/quarkus-app/lib/ lib/
COPY --chown=185 target/quarkus-app/app/ app/
COPY --chown=185 target/quarkus-app/quarkus/ quarkus/
COPY --chown=185 target/quarkus-app/quarkus-run.jar quarkus-run.jar
EXPOSE 8070
USER 185
ENTRYPOINT ["java", "-jar", "quarkus-run.jar"]
