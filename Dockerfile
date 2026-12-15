# 이미지 안에서 빌드하지 않는다. 테스트 단계(./gradlew build)가 만든 jar만 담는다.
#   로컬: ./gradlew bootJar && docker build -t venfit-backend .
# 셸 없는 distroless(비루트 65532). 디버깅은 kubectl debug로 임시 컨테이너를 붙인다.
FROM gcr.io/distroless/java25-debian13:nonroot@sha256:1824306a43ade0e23658a606e8b6bd4422778a5e5d437cfc7c4035dce32396ca
WORKDIR /app
COPY build/libs/app.jar app.jar
USER 65532
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
