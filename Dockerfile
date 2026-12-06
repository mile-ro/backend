# 1단계: JDK로 jar를 만든다. 이 단계의 파일(소스, Gradle 캐시)은 최종 이미지에 안 들어간다
FROM eclipse-temurin:25-jdk AS build
WORKDIR /app

# 의존성을 먼저 받아 둔다. build.gradle이 안 바뀌면 이 층은 캐시를 써서 다시 안 받는다
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN ./gradlew --no-daemon dependencies > /dev/null

# 소스만 바뀌면 여기부터 다시 빌드한다. 테스트는 CI가 따로 돌리므로 이미지 빌드에서는 뺀다
COPY src src
RUN ./gradlew --no-daemon bootJar -x test

# 2단계: 실행에는 JRE만 있으면 된다 (JDK보다 작다)
FROM eclipse-temurin:25-jre
WORKDIR /app

# root로 돌리지 않는다. 앱이 털려도 컨테이너 안 root 권한을 얻지 못하게
RUN useradd --system --no-create-home app
USER app

COPY --from=build /app/build/libs/*.jar app.jar

EXPOSE 8080

# exec 형식(JSON 배열): java가 PID 1이 되어 docker stop의 SIGTERM을 직접 받는다
# 문자열 형식이면 sh가 PID 1이 되고 SIGTERM이 java에 안 전해져서 graceful shutdown 없이 강제 종료된다
# MaxRAMPercentage: 컨테이너 메모리 제한(mem_limit) 안에서 힙 크기를 정한다
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
