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

# Copy application JAR
COPY --from=build /app/target/*.jar app.jar

EXPOSE 2005

ENTRYPOINT ["java", "-jar", "app.jar"]