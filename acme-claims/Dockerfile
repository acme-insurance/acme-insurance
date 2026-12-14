# Quarkus JVM image, fast-jar layout. Run `mvn package` first: the build output is copied from target/quarkus-app.
FROM eclipse-temurin:25-jre
WORKDIR /deployments
COPY target/quarkus-app/lib/ lib/
COPY target/quarkus-app/app/ app/
COPY target/quarkus-app/quarkus/ quarkus/
COPY target/quarkus-app/quarkus-run.jar quarkus-run.jar
ENTRYPOINT ["java", "-jar", "quarkus-run.jar"]
