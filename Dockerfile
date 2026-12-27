# The app: Spring Boot with the website inside. Each FROM starts a new stage; only the last one is kept.

# 1. Build the website
FROM node:24-slim AS website
WORKDIR /build/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

# 2. Build the backend with the website in its static folder
FROM eclipse-temurin:21-jdk AS backend
WORKDIR /build/backend
# the libraries come first, so Docker downloads them again only when pom.xml changes
COPY backend/.mvn .mvn
COPY backend/mvnw backend/pom.xml ./
RUN ./mvnw -B dependency:go-offline
COPY backend/src src
COPY --from=website /build/backend/src/main/resources/static src/main/resources/static
# the tests run on GitHub, so skip them here
RUN ./mvnw -B package -Dmaven.test.skip=true

# 3. Run it, with Java only
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=backend /build/backend/target/ecrp-backend-*.jar app.jar
# Spring reads application.properties from the folder it starts in. The template has the upload limits and
# batch settings; docker-compose.yml overrides its addresses and passwords.
COPY backend/src/main/resources/application.properties.example application.properties
# don't run as root
RUN useradd --system ecrp
USER ecrp
EXPOSE 8080
CMD ["java", "-jar", "app.jar"]
