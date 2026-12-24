# spring-boot-batch-skeleton
Spring Boot 4 + Spring Batch 6 single-module batch template with domain packages and separated job repository and business databases

## 예시 도메인: 정산

정산은 이 템플릿의 구조를 보여 주는 **예시 도메인**입니다. 새 프로젝트는 정산을 지우고 자기 도메인을 넣습니다. `BatchApplication`과 `shared` 패키지는 정산을 참조하지 않아요.

정산에 속한 파일은 다음 위치에 있습니다.

| 위치 | 내용 |
|---|---|
| `src/main/java/com/example/batch/settlement/` | 도메인, 잡, DB와 JSON 구현 |
| `src/main/resources/schema.sql`, `data.sql` | 업무 테이블과 예시 데이터. 지금은 전부 정산의 것입니다 |
| `src/test/java/com/example/batch/settlement/` | 정산 테스트 |
| `src/test/java/com/example/batch/BatchApplicationTest.java` | 공통 테스트지만 정산의 테이블 이름을 확인합니다 |
| `docs/settlement.md`, `docs/architecture.md` | 정산 정의. 아키텍처 문서는 정산을 예로 듭니다 |
| `README.md` | 이 절과 `settlementJob` 실행 절 |
| `build.gradle`, `gradle/libs.versions.toml` | `jackson-databind` 의존성. 지금은 정산리포트만 씁니다 |
| `.gitignore` | `/reports/` |
| `scripts/smoke-test.sh` | 공통 스크립트지만 `settlementJob`과 정산 파라미터로 검사합니다 |

설정 값 `settlement.*`는 `application.yml`에 없습니다. 기본값이 코드에 있습니다.

## 요구 사항

- JDK 25. Gradle은 설치하지 않아도 됩니다. 저장소의 Gradle Wrapper를 사용합니다.

## 빌드와 테스트

| 명령 | 하는 일 |
|---|---|
| `./gradlew build` | 컴파일, 테스트, 실행 jar 생성 |
| `./gradlew test` | 테스트만 실행 |
| `./gradlew bootRun` | 잡 실행. 아래처럼 잡 이름과 파라미터를 함께 줍니다 |
| `scripts/smoke-test.sh` | 빌드한 jar를 실행해 종료 코드를 검사합니다. `./gradlew build` 뒤에 실행합니다. bash가 필요해요 |

제거 예정 API를 쓰거나 다른 컴파일 경고가 있으면 컴파일이 실패합니다. 의존성 버전은 `gradle/libs.versions.toml`에서 관리합니다.

## 잡 이름

`spring.batch.job.name`은 필수입니다. 잡이 하나뿐이어도 이름을 써야 합니다. 이름이 없으면 잡을 실행하지 않고 종료 코드 1로 끝나요.

`spring.batch.job.enabled=false`이면 잡을 실행하지 않으므로 이름도 검사하지 않습니다.

## 종료 코드

| 종료 코드 | 상황 |
|---|---|
| `0` | 잡이 `COMPLETED` |
| `1` | 시작 오류. 잡 이름 없음, 없는 잡 이름, 필수 파라미터 누락, 이미 완료한 실행, DB 접속 실패 같은 예외 |
| `4` | 잡이 `STOPPED` |
| `5` | 잡이 `FAILED` |

- `4`와 `5`는 Spring Boot의 `JobExecutionExitCodeGenerator`가 `BatchStatus`의 순번으로 정합니다.
- `1`의 원인은 로그의 예외 메시지로 구분합니다.
- `0`, `1`, `5`는 `scripts/smoke-test.sh`가 실제 jar로 검사합니다.

## settlementJob 실행

매출일 하루를 정산합니다. `soldDate`는 필수입니다. 처음 실행하면 업무 DB에 예시 데이터가 생겨요. `2026-04-01`의 거래 4건을 정산합니다.

```bash
./gradlew build
java -jar build/libs/spring-boot-batch-skeleton.jar --spring.batch.job.name=settlementJob soldDate=2026-04-01
```

Gradle로 바로 실행할 수도 있습니다.

```bash
./gradlew bootRun --args='--spring.batch.job.name=settlementJob soldDate=2026-04-01'
```

실행이 끝나면 가맹점마다 정산리포트 JSON 파일이 생깁니다.

```
reports/2026-04-01/M001.json
reports/2026-04-01/M002.json
```

- 필드와 쓰는 방식은 [docs/settlement.md](docs/settlement.md#정산리포트)에 있습니다.
- `reports/<매출일>` 폴더는 잡이 통째로 바꿉니다. 이 폴더에 다른 파일을 두지 않습니다.

| 상황 | 실행 방법 |
|---|---|
| 실패한 실행의 재시작 | 같은 파라미터로 다시 실행합니다. 하루치를 처음부터 다시 정산합니다 |
| 완료한 매출일의 재정산 | 새 파라미터를 덧붙입니다. 예: `soldDate=2026-04-01 run=2`. 이전에 쓰지 않은 값을 씁니다 |

완료한 파라미터로 다시 실행하면 Spring Batch가 실행을 거절합니다.

| 설정 | 기본값 | 뜻 |
|---|---|---|
| `settlement.chunk-size` | `100` | 한 트랜잭션에서 정산하는 거래 수 |
| `settlement.holidays` | 없음 | 지급일 계산에서 뺄 휴일. 예: `2026-05-05,2026-05-25` |
| `settlement.report-dir` | `reports` | 정산리포트를 쓰는 폴더. 상대 경로는 실행한 폴더가 기준입니다 |

## 데이터베이스

잡 실행 이력은 메타 DB에, 업무 데이터는 업무 DB에 저장합니다. 로컬에서는 H2 파일 DB 두 개를 씁니다. 따로 설치할 것이 없고, 프로세스를 다시 실행해도 잡 이력이 남아요.

| 구분 | 설정 | 로컬 파일 |
|---|---|---|
| 메타 DB | `batch.job-repository.datasource.*` | `data/job-repository.mv.db` |
| 업무 DB | `spring.datasource.*` | `data/business.mv.db` |

- 파일은 애플리케이션이 DB에 처음 접속할 때 생깁니다. 처음부터 다시 시작하려면 `data` 폴더를 지웁니다.
- 경로는 실행한 폴더를 기준으로 합니다. 다른 폴더에서 실행하면 다른 DB를 씁니다.
- 로컬 DB 파일 하나는 한 번에 한 프로세스만 열 수 있습니다.
- 애플리케이션을 시작할 때마다 업무 DB에 `schema.sql`과 `data.sql`을 실행합니다. 없는 테이블과 예시 행만 만듭니다. 이미 있는 테이블과 행은 고치지 않아요. 스키마를 바꿨으면 `data` 폴더를 지웁니다.

운영에서는 `application.yml`의 로컬용 값을 덮어씁니다. 예를 들어 환경 변수를 씁니다.

| 환경 변수 | 값 |
|---|---|
| `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | 업무 DB 접속 정보 |
| `BATCH_JOBREPOSITORY_DATASOURCE_URL`, `BATCH_JOBREPOSITORY_DATASOURCE_USERNAME`, `BATCH_JOBREPOSITORY_DATASOURCE_PASSWORD` | 메타 DB 접속 정보 |
| `SPRING_BATCH_JDBC_INITIALIZESCHEMA` | `never`. 메타 테이블은 미리 만듭니다 |
| `SPRING_SQL_INIT_MODE` | `never`. 업무 테이블은 미리 만듭니다 |

`SPRING_SQL_INIT_MODE`를 빠뜨리면 운영 업무 DB에 `schema.sql`과 `data.sql`의 예시 데이터를 넣으려고 시도합니다.

H2가 아닌 DB를 쓰면 JDBC 드라이버 의존성을 추가해야 합니다.
