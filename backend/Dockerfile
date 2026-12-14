# syntax=docker/dockerfile:1
#
# Tüm Spring Boot servisleri için ortak, çok aşamalı (multi-stage) imaj. Hangi servisin derleneceği SERVICE
# argümanıyla seçilir; böylece altı servis aynı tarifi paylaşır, birinde yapılan düzeltme hepsine geçer.
#
#   docker build -f backend/Dockerfile --build-arg SERVICE=auth-service -t cuzdan/auth-service backend
#
# Aşamalar:
#   1. build    – JDK + Maven Wrapper ile yalnızca istenen servis ve bağımlı olduğu modüller (common-lib) derlenir
#   2. extract  – fat jar, Spring Boot katmanlarına ayrılır (bağımlılıklar / loader / snapshot / uygulama kodu)
#   3. runtime  – yalnızca JRE; root olmayan kullanıcıyla çalışır
#
# Testler imaj içinde çalıştırılmaz (-DskipTests): testler Testcontainers ile Docker'a ihtiyaç duyar ve
# imaj derlemesinin işi değildir; geliştirme makinesinde / CI'da `./mvnw test` ile koşulur.

ARG JAVA_VERSION=21

# ---------- 1. build ----------
FROM eclipse-temurin:${JAVA_VERSION}-jdk-alpine AS build
ARG SERVICE
RUN test -n "$SERVICE" || (echo "SERVICE build argümanı zorunlu (ör. --build-arg SERVICE=auth-service)" && false)
WORKDIR /workspace

# Önce yalnızca Maven tanımları: kaynak kodu değişse de bu katmanlar önbellekten gelir
COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY common-lib/pom.xml common-lib/
COPY discovery-server/pom.xml discovery-server/
COPY api-gateway/pom.xml api-gateway/
COPY auth-service/pom.xml auth-service/
COPY budget-service/pom.xml budget-service/
COPY group-service/pom.xml group-service/
COPY notification-service/pom.xml notification-service/

COPY common-lib/src common-lib/src
COPY ${SERVICE}/src ${SERVICE}/src

# ~/.m2 BuildKit önbelleğinde: bağımlılıklar bir kez iner, sonraki derlemeler ve diğer servisler aynı önbelleği kullanır
RUN --mount=type=cache,target=/root/.m2 \
    ./mvnw -B -q -pl ${SERVICE} -am package -DskipTests \
 && cp ${SERVICE}/target/${SERVICE}-*.jar /workspace/application.jar

# ---------- 2. extract ----------
FROM eclipse-temurin:${JAVA_VERSION}-jre-alpine AS extract
WORKDIR /extract
COPY --from=build /workspace/application.jar application.jar
RUN java -Djarmode=tools -jar application.jar extract --layers --launcher --destination layers

# ---------- 3. runtime ----------
FROM eclipse-temurin:${JAVA_VERSION}-jre-alpine
ARG SERVICE
ARG PORT=8080
LABEL org.opencontainers.image.title="cuzdan-${SERVICE}"

RUN addgroup -S app && adduser -S -G app app
WORKDIR /app

# Değişme sıklığına göre sıralı: kod değişince yalnızca son katman yeniden indirilir/gönderilir
COPY --from=extract /extract/layers/dependencies/ ./
COPY --from=extract /extract/layers/spring-boot-loader/ ./
COPY --from=extract /extract/layers/snapshot-dependencies/ ./
COPY --from=extract /extract/layers/application/ ./

USER app
EXPOSE ${PORT}

# Konteynerin bellek sınırına uyum: heap, konteynere verilen belleğin %75'i. Gerekirse compose'da ezilebilir.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError -Duser.timezone=UTC"

ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
