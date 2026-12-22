# FYNORA backend - canli ortam imaji (Railway bu dosyayi otomatik kullanir).
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
# Testler yayindan once yerelde test-backend.bat ile calistirilir (gercek PostgreSQL gerektirirler).
RUN mvn -B -q -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
ENV SPRING_PROFILES_ACTIVE=prod
# Kucuk sunucularda (512 MB) bellek tasmasini onlemek icin.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=55 -XX:+UseSerialGC"
ENTRYPOINT ["java", "-jar", "app.jar"]
