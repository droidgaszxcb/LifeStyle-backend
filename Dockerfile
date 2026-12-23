# 베이스 이미지 설정
FROM eclipse-temurin:21-jre

# 컨테이너 > 기본 작업 디렉터리 지정
WORKDIR /app

# 한국 시간으로 설정
ENV TZ=Asia/Seoul

# 호스트 > (복사) > 컨테이너
COPY build/libs/*.jar app.jar
EXPOSE 8080

# 컨테이너 실행 시 자동으로 실행되는 명령어
ENTRYPOINT [ "java", "-Xmx2g", "-jar", "/app/app.jar" ]