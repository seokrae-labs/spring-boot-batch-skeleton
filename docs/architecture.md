# 아키텍처

이 문서는 템플릿의 구조와 그렇게 정한 이유를 설명합니다. 용어와 계산 규칙은 [settlement.md](settlement.md)에 있어요.

## 패키지 구조

패키지는 도메인으로 먼저 나누고, 도메인 안에서 계층으로 나눕니다. 지금 도메인은 `settlement` 하나입니다.

```
com.example.batch
├── BatchApplication
├── settlement/
│   ├── domain/          순수 Java. 업무 규칙, 저장소 인터페이스
│   ├── job/             Job, Step, 트랜잭션 경계 (application 계층 역할)
│   └── infrastructure/  DB, 파일
└── shared/batch/        메타 DB 설정, 실행과 복구
```

| 패키지 | 두는 것 | 두지 않는 것 |
|---|---|---|
| `settlement.domain` | 계산 규칙, 애그리거트, 저장소 인터페이스 | Spring, JDBC, Jackson 타입과 애너테이션 |
| `settlement.job` | Job과 Step 구성, 실행 순서, 트랜잭션 경계 | SQL, 파일 형식 |
| `settlement.infrastructure` | `domain` 인터페이스의 구현, SQL, JSON 형식 | 업무 규칙, Step 구성 |
| `shared.batch` | 메타 DB 설정, 실행과 복구 | 특정 도메인의 업무 규칙 |

도메인의 클래스는 `domain`, `job`, `infrastructure`나 그 하위 패키지에만 둡니다. 의존 규칙은 세 패키지에만 적용되기 때문입니다. 다른 패키지를 허용하면, 그 패키지로 의존 규칙을 피할 수 있어요.

도메인마다 `docs/<도메인>.md`에 카탈로그를 둡니다. 용어, 모델, 규칙, 경계를 적어 업무에서 쓰는 말과 코드의 이름을 맞춥니다. `DomainCatalogTest`는 `domain` 패키지의 타입과 카탈로그의 모델 표가 같은지 검사합니다.

## 의존 방향

```
settlement.job ──────────────▶ settlement.domain ◀────────────── settlement.infrastructure
```

1. `domain`은 Java 표준 라이브러리와 `domain`에만 의존합니다.
2. `job`은 `infrastructure`에 의존하지 않습니다.
3. `infrastructure`는 `job`에 의존하지 않습니다.
4. 도메인끼리는 의존하지 않습니다. `shared`는 예외입니다.
5. `BatchApplication`과 `shared`는 도메인에 의존하지 않습니다. 예시 도메인을 지우고 다른 도메인을 넣을 수 있게 하기 위해서입니다.

`job`은 `infrastructure`의 구현을 직접 참조하지 않습니다. `domain`의 인터페이스나 Spring의 타입으로 주입받아요.

모듈이 하나라서 컴파일러는 패키지 경계를 막지 못합니다. 대신 ArchUnit 테스트인 `ArchitectureTest`가 위 규칙과 클래스를 두는 패키지를 검사합니다.

## DB 분리

잡 실행 이력을 담는 메타 DB와 업무 데이터를 담는 업무 DB를 분리합니다.

| 구분 | 메타 DB | 업무 DB |
|---|---|---|
| 담는 것 | Spring Batch의 잡 실행 이력 | 거래, 가맹점 계약, 정산 |
| 설정 | `batch.job-repository.datasource.*` | `spring.datasource.*` |
| 주입 | `@BatchDataSource`, `@BatchTransactionManager`로만 주입 | 이름 없이 주입하면 업무 DB |

### 분리하는 이유

- 업무 DB에 Spring Batch 테이블을 만들지 않습니다.
- 업무 DB를 건드리지 않고 잡 이력을 관리할 수 있습니다.

### 구성 규칙

- 메타 DB의 빈에는 `@Bean(defaultCandidate = false)`를 지정합니다. 이름 없는 주입에서 메타 DB를 빼기 위해서입니다.
- 업무 DB에 접근하는 Step은 업무 DB의 트랜잭션 관리자를 지정합니다. `StepTransactionRules` 테스트가 빠진 Step을 찾습니다.
- 운영 메타 DB에는 메타 테이블을 미리 만듭니다. 애플리케이션은 내장 DB에서만 스키마를 만듭니다. Spring Boot의 기본값입니다.
- 로컬의 H2 파일 DB는 내장 DB로 판정되지 않습니다. 그래서 `local` 프로필(`application-local.yml`)이 메타 DB와 업무 DB의 초기화를 켭니다.

### 분리의 대가와 대응

두 DB는 한 트랜잭션으로 묶이지 않습니다. 두 커밋 사이에 프로세스가 종료되면, 메타 DB의 기록은 업무 DB의 상태와 다릅니다. 커밋 순서는 시점마다 달라요.

| 시점 | 먼저 커밋하는 DB | 두 커밋 사이에 종료되면 |
|---|---|---|
| 청크를 처리하는 도중 | 메타 DB | 진행 위치가 업무 DB보다 앞섭니다. 저장한 위치에서 이어 쓰면 청크 하나가 빠집니다 |
| Step이 끝날 때 | 업무 DB | 업무 데이터는 다 썼지만 Step은 완료로 남지 않습니다. 지우지 않고 Step을 다시 실행하면 데이터가 중복되거나, 기본 키 위반으로 실패합니다 |

그래서 업무 DB에 쓰는 잡은 다음 방식으로 만듭니다.

1. 대상 범위의 기존 결과를 지웁니다.
2. 처음부터 다시 씁니다.
3. 리더의 진행 위치를 저장하지 않습니다(`saveState(false)`).

재시작하면 하루치를 처음부터 다시 계산합니다. 대신 누락과 중복이 생기지 않습니다.

`settlementJob`의 Step 순서는 다음과 같습니다.

| 순서 | Step | 하는 일 |
|---|---|---|
| 1 | `verifyTransactionsStep` | 거래가 없으면 실패합니다. 기존 정산은 남습니다 |
| 2 | `clearSettlementsStep` | 매출일의 정산을 지웁니다. 지운 건수는 `WRITE_COUNT`에 남깁니다 |
| 3 | `settleTransactionsStep` | 거래 한 건마다 정산 한 건을 저장합니다 |
| 4 | `verifySettlementsStep` | 거래와 정산의 건수, 거래 금액 합이 다르면 실패합니다 |
| 5 | `exportReportStep` | 정산 테이블을 읽어 가맹점별 JSON 리포트를 씁니다. 쓴 파일 수는 `WRITE_COUNT`에 남깁니다 |

모든 Step에 `allowStartIfComplete(true)`를 지정합니다. Spring Batch는 재시작할 때 완료한 Step을 건너뛰어요. 삭제만 다시 실행하고 저장을 건너뛰면 정산이 비게 됩니다. `JobRules` 테스트가 모든 잡에서 빠진 Step을 찾습니다.

### 리더의 메모리

PostgreSQL 드라이버는 `fetchSize`를 지정하지 않으면 조회 결과를 모두 메모리에 올립니다. 거래가 많은 날에는 힙이 부족해져요. 그래서 `transactionReader`는 `fetchSize`를 지정해 1,000건씩 읽습니다.

- 드라이버가 나눠 읽으려면 읽기 연결의 auto-commit도 꺼져 있어야 합니다. `JdbcCursorItemReaderBuilder`가 기본으로 끕니다.
- `SettlementJobPostgresqlTest`는 첫 거래를 읽은 뒤 DB 연결을 끊습니다. 남은 거래를 끝까지 읽을 수 있으면, 이미 모두 메모리에 올린 것이므로 실패합니다.

리포트는 나눠 읽지 않습니다. `exportReportStep`은 가맹점마다 하루치 정산을 `List`로 읽어요. 요약과 상세를 `SettlementReport` 하나로 만들어 예시를 단순하게 두기 위해서입니다. 대신 하루 거래가 아주 많은 가맹점이 있으면 힙을 늘려야 합니다. 측정값은 README의 [큰 가맹점과 힙 크기](../README.md#큰-가맹점과-힙-크기)에 있습니다.

### 같은 범위의 동시 실행

Spring Batch는 파라미터가 모두 같은 실행만 막습니다. `run=2`를 덧붙이면 같은 매출일의 잡 두 개가 함께 지우고 쓸 수 있어요. `OverlappingRunGuard`가 이 실행을 첫 Step 전에 실패시킵니다.

- 메타 DB에서 같은 잡, 같은 대상 파라미터의 `STARTING`, `STARTED`, `STOPPING` 실행을 찾습니다.
- 자기 실행을 저장한 뒤에 다른 실행을 찾습니다. 두 실행이 거의 동시에 시작해도 적어도 하나는 상대를 찾습니다. 이때 둘 다 실패할 수 있습니다. 데이터는 바뀌지 않으므로 다시 실행합니다.
- 메타 DB를 함께 쓰는 실행끼리만 막습니다.
- 강제 종료로 `STARTED`가 남으면, `recover`하기 전에는 그 범위를 다시 실행할 수 없습니다. 앞 프로세스가 끝났는지 확인하는 단계를 건너뛰지 않게 하기 위해서입니다.

## 로그

잡이 실행되는 동안의 로그에는 `[잡 이름 실행 ID]`가 붙습니다. 값이 없는 로그에는 `[- -]`가 붙어요.

- `shared.batch`가 `AbstractJob`을 상속한 모든 잡 빈에 `MdcJobListener`를 등록합니다. 잡 코드에는 등록이 드러나지 않습니다.
- 리스너는 잡이 시작할 때 MDC(로그에 붙일 값을 스레드별로 담는 곳)에 값을 넣고, 잡이 끝나면 지웁니다.
- 출력 모양은 `application.yml`의 `logging.pattern.level`이 정합니다.

다음 로그에는 값이 붙지 않습니다.

- 잡 실행 전후의 로그. Spring Batch의 `launched`, `completed` 로그가 여기에 속합니다.
- 다른 스레드의 로그.
- `JobStep`으로 안쪽 잡을 실행한 뒤의 바깥 잡 로그. 안쪽 잡이 끝날 때 값을 지웁니다.

## 종료

SIGTERM을 받으면 `RunningJobStopper`가 DB 커넥션 풀이 닫히기 전에 잡을 멈춥니다. 사용법과 대기 한도는 [README](../README.md#sigterm으로-종료하기)에 있습니다.

- `shared.batch`가 `AbstractJob`을 상속한 모든 잡 빈에 `RunningJobStopper`를 등록합니다.
- `JobOperator`의 호출도 추적합니다. 메타 DB에 실행을 만들고 잡을 시작하기 전에 SIGTERM을 받아도, 호출이 끝날 때까지 기다립니다. 종료를 시작한 뒤의 호출은 거절합니다.
- 종료 스레드는 실행 중인 Step에 중지 표시(`setTerminateOnly`)만 합니다. 상태는 잡을 실행하던 스레드가 저장합니다.
- `JobOperator.stop`은 쓰지 않습니다. 이 메서드는 잡이 끝나기 전에 메타 DB에 `STOPPED`를 저장합니다. 그러면 처리 중인 잡과 다시 시작한 잡이 겹칠 수 있습니다.
- Tasklet은 호출 한 번이 끝나야 멈춥니다. 오래 걸리는 Tasklet은 일을 나눠 `RepeatStatus.CONTINUABLE`을 돌려줍니다.
- H2는 JVM이 종료될 때 DB를 스스로 닫습니다. 잡이 상태를 저장하기 전에 닫히지 않도록 로컬 DB의 URL에 `DB_CLOSE_ON_EXIT=FALSE`를 지정합니다.

## 빌드 단위

Gradle 모듈은 하나입니다. 모든 잡이 실행 jar 하나에 들어갑니다. 도메인이 하나인 시작 단계에는 멀티 모듈의 파일 수가 부담이라서 고르지 않았습니다. 멀티 모듈이 필요하면 [spring-batch-skeleton](https://github.com/seokrae-labs/spring-batch-skeleton)을 사용하세요.
