FROM gradle:9.9.2-jdk17 AS builder
COPY BowtieJsonSchemaValidator.java /opt/app/BowtieJsonSchemaValidator.java
COPY BowtieJsonSchemaValidatorTest.java /opt/app/BowtieJsonSchemaValidatorTest.java
COPY build.gradle /opt/app/build.gradle
WORKDIR /opt/app
RUN gradle test jar --no-daemon

FROM bellsoft/liberica-openjdk-alpine:27
COPY --from=builder /opt/app/build/libs /opt/app
CMD ["java", "-jar", "/opt/app/harness.jar"]
