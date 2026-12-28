# 백엔드를 Docker 이미지로 만든다. 로컬과 서버가 같은 이미지를 쓴다.

# 1단계: 실행 파일(jar)을 만든다
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
# 소스보다 먼저 라이브러리를 받아 둔다 (소스만 바뀌면 이 단계는 다시 돌지 않는다)
RUN sh ./gradlew --no-daemon dependencies > /dev/null
COPY src src
RUN sh ./gradlew --no-daemon bootJar -x test

# 2단계: 실행에 필요한 것만 담는다
FROM eclipse-temurin:25-jre
# 관리자 권한이 아닌 계정으로 띄운다
RUN useradd --system --uid 10001 backend
WORKDIR /app
# bootJar 만 돌렸으므로 실행 파일은 하나다 (버전이 바뀌어도 이 줄은 그대로 둔다)
COPY --from=build /workspace/build/libs/*.jar backend.jar
USER backend
ENTRYPOINT ["java", "-jar", "backend.jar"]
