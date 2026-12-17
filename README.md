# venfit-backend

사내 벤핏 백엔드 API. Spring Boot 4.2, Java 25, PostgreSQL 16.

## 로컬 실행

```
./gradlew build        # 테스트 + build/libs/app.jar
SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/venfit \
SPRING_DATASOURCE_USERNAME=postgres SPRING_DATASOURCE_PASSWORD=... \
./gradlew bootRun
```

DB 접속값은 환경 변수로만 받는다. 클러스터에서는 External Secrets가 RDS 비밀을 넣는다.

| 주소 | 용도 | DB가 끊기면 |
|---|---|---|
| `/actuator/health/liveness` | liveness 프로브 | 200 (재시작하지 않음) |
| `/actuator/health/readiness` | readiness 프로브 | 503 (트래픽만 뺌) |

## 배포 (Jenkinsfile)

배포 계획서의 단계를 그대로 따른다: 테스트 → Semgrep → Trivy 비밀정보·IaC → 이미지 빌드(BuildKit) → 취약점 검사·SBOM → 차단 게이트 → ECR 푸시·다이제스트 기록.

- 차단 기준: Semgrep ERROR, 비밀정보, IaC HIGH 이상, 수정판이 있는 HIGH·CRITICAL 취약점.
- 검사·빌드 파드에는 AWS 권한이 없다. 푸시 단계만 `ecr-push` 서비스 계정 파드에서 돌고, 검사를 통과한 tar를 그대로 올린다.
- 푸시와 배포 저장소 기록은 `main` 브랜치에서만 한다.

Jenkins와 인프라에 먼저 있어야 하는 것:

- Multibranch Pipeline 작업, Kubernetes·Slack 플러그인
- 전역 환경 변수 `ECR_REGISTRY`(`<계정ID>.dkr.ecr.ap-northeast-2.amazonaws.com`), `SBOM_BUCKET`
- 자격 증명 `github-deploy`: venfit-deploy에 push할 수 있는 토큰
- `cicd` 네임스페이스 서비스 계정 `ecr-push`(IRSA: `venfit-customer-a/backend` 푸시, SBOM 버킷 쓰기)
- venfit-deploy의 `backend/values.yaml`에 `digest:` 줄 하나
