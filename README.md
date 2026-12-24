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

## 데이터베이스

잡 실행 이력은 메타 DB에, 업무 데이터는 업무 DB에 저장합니다. 로컬에서는 H2 파일 DB 두 개를 씁니다. 따로 설치할 것이 없고, 프로세스를 다시 실행해도 잡 이력이 남아요.

| 구분 | 설정 | 로컬 파일 |
|---|---|---|
| 메타 DB | `batch.job-repository.datasource.*` | `data/job-repository.mv.db` |
| 업무 DB | `spring.datasource.*` | `data/business.mv.db` |

- 파일은 애플리케이션이 DB에 처음 접속할 때 생깁니다. 처음부터 다시 시작하려면 `data` 폴더를 지웁니다.
- 경로는 실행한 폴더를 기준으로 합니다. 다른 폴더에서 실행하면 다른 DB를 씁니다.
- 로컬 DB 파일 하나는 한 번에 한 프로세스만 열 수 있습니다.

운영에서는 `application.yml`의 로컬용 값을 덮어씁니다. 예를 들어 환경 변수를 씁니다.

| 환경 변수 | 값 |
|---|---|
| `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | 업무 DB 접속 정보 |
| `BATCH_JOBREPOSITORY_DATASOURCE_URL`, `BATCH_JOBREPOSITORY_DATASOURCE_USERNAME`, `BATCH_JOBREPOSITORY_DATASOURCE_PASSWORD` | 메타 DB 접속 정보 |
| `SPRING_BATCH_JDBC_INITIALIZESCHEMA` | `never`. 메타 테이블은 미리 만듭니다 |

H2가 아닌 DB를 쓰면 JDBC 드라이버 의존성을 추가해야 합니다.
