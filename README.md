# spring-boot-batch-skeleton
Spring Boot 4 + Spring Batch 6 single-module batch template with domain packages and separated job repository and business databases

## 요구 사항

- JDK 25. Gradle은 설치하지 않아도 됩니다. 저장소의 Gradle Wrapper를 사용합니다.

## 빌드와 테스트

| 명령 | 하는 일 |
|---|---|
| `./gradlew build` | 컴파일, 테스트, 실행 jar 생성 |
| `./gradlew test` | 테스트만 실행 |
| `./gradlew bootRun` | 애플리케이션 실행. 아직 잡이 없어서 바로 종료합니다 |

제거 예정 API를 쓰거나 다른 컴파일 경고가 있으면 컴파일이 실패합니다. 의존성 버전은 `gradle/libs.versions.toml`에서 관리합니다.
