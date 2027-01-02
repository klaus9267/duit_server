FROM gradle:8.14.3-jdk17 AS builder

WORKDIR /app

COPY gradlew .
COPY gradle gradle
COPY build.gradle .
COPY settings.gradle .

RUN chmod +x gradlew && ./gradlew dependencies --no-daemon || true

COPY . .
RUN chmod +x gradlew && ./gradlew bootJar

# 시험(test.yml)과 같은 Temurin 17. 배포할 때마다 그때의 보안 수정이 들어오게 부 버전을 못 박지 않는다.
# openjdk 이미지는 2022년 17.0.2 에서 멈췄고, 0으로 채운 ECDSA 서명을 맞다고 해(CVE-2022-21449) App Store 구매와 TLS 상대를 속일 수 있다
FROM eclipse-temurin:17-jdk-noble

ENV APP_HOME=/apps
WORKDIR $APP_HOME

COPY --from=builder /app/build/libs/*.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]

