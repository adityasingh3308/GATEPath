
# ==========================================
# STAGE 1: BUILD APPLICATION
# ==========================================

FROM maven:3.9.9-eclipse-temurin-17 AS build

WORKDIR /app

# Copy Maven configuration
COPY pom.xml .

# Download dependencies
RUN mvn dependency:go-offline

# Copy source code
COPY src ./src

# Build Spring Boot JAR
RUN mvn clean package -DskipTests


# ==========================================
# STAGE 2: RUN APPLICATION
# ==========================================

FROM eclipse-temurin:17-jre

WORKDIR /app

# Copy TiDB CA certificate
COPY certs/ca.pem /app/certs/ca.pem

# Import certificate into Java truststore
RUN keytool -importcert \
    -noprompt \
    -trustcacerts \
    -alias tidb-cloud-ca \
    -file /app/certs/ca.pem \
    -keystore $JAVA_HOME/lib/security/cacerts \
    -storepass changeit

# Copy application JAR from build stage
COPY --from=build /app/target/*.jar app.jar

EXPOSE 2005

ENTRYPOINT ["java", "-jar", "app.jar"]
