FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY . .
RUN mvn -q verify

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/spa-salon-1.0.0.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
