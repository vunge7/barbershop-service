# syntax=docker/dockerfile:1
# Imagem da API: compila com JDK 17 e corre com JRE 17

FROM eclipse-temurin:17-jdk AS build
WORKDIR /src
COPY .mvn .mvn
COPY mvnw pom.xml ./
COPY src src
# O repositório Maven fica numa cache do BuildKit: só se descarrega o que falta, e não se perde entre builds.
# Repete as transferências que falham (ligações lentas ou instáveis).
# Os testes precisam de Docker (Testcontainers): correm fora da imagem com ./mvnw verify
RUN --mount=type=cache,target=/root/.m2 \
    chmod +x mvnw && \
    ./mvnw -B -ntp -DskipTests \
      -Daether.connector.http.retryHandler.count=10 \
      -Daether.connector.requestTimeout=600000 \
      package && \
    cp target/barbershop-api-*.jar /src/app.jar

FROM eclipse-temurin:17-jre
WORKDIR /app
RUN groupadd --system app && useradd --system --gid app app
COPY --from=build /src/app.jar app.jar
USER app
EXPOSE 8080
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -Duser.timezone=UTC"
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
