# 운영 이미지 (Fly.io가 이 파일로 빌드한다). 테스트는 CI에서 돌리므로 여기서는 jar만 만든다.

# 1단계: jar 빌드
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
RUN ./gradlew --no-daemon dependencies > /dev/null   # 의존성만 먼저 받아 캐시 (코드만 바뀌면 다시 안 받음)
COPY src src
RUN ./gradlew --no-daemon bootJar -x test && cp build/libs/*-SNAPSHOT.jar /app.jar

# 2단계: 실행 (JRE만, root가 아닌 사용자)
FROM eclipse-temurin:21-jre
RUN useradd --system --uid 1001 app
USER app
COPY --from=build /app.jar /app/app.jar
EXPOSE 8080
# 메모리 512MB 서버에 맞춤: 힙은 메모리의 60%, 스레드 스택을 줄이고, 작은 서버에 맞는 SerialGC
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -Xss512k -XX:+UseSerialGC -XX:TieredStopAtLevel=1"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
