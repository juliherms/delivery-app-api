# Imagem da API para o docker compose local (fatia 9).
# Compila dentro do Docker (Maven + JDK 21): não exige Java nem Maven no PC.
# O src/main/docker/Dockerfile.jvm gerado pelo Quarkus continua como está (pede um package prévio).

FROM maven:3.9-eclipse-temurin-21 AS build
# Perfil de empacotamento: "prod" por padrão. A decisão de incluir rotas e extensões só de dev/test é tomada nesta etapa.
ARG QUARKUS_PERFIL=prod
# "true" só na imagem do api-dev: inclui o Swagger UI no jar (em produção ele não existe).
ARG SWAGGER_UI_INCLUIDO=false
WORKDIR /build
COPY pom.xml .
COPY src ./src
# O cache do Maven fica fora das camadas: o segundo build não baixa tudo de novo.
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q package -Dmaven.test.skip=true -Dquarkus.profile=${QUARKUS_PERFIL} -Dquarkus.swagger-ui.always-include=${SWAGGER_UI_INCLUIDO}

FROM eclipse-temurin:21-jre
RUN groupadd --system app && useradd --system --gid app app
WORKDIR /app
COPY --from=build --chown=app:app /build/target/quarkus-app/ /app/
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/quarkus-run.jar"]
