# AGENTS.md

코딩 에이전트가 따르는 저장소 규칙입니다. 설계 이유는 [docs/architecture.md](docs/architecture.md)에 있어요. 작업에 이 규칙을 바꿔야 하면, 코드를 고치기 전에 관리자에게 묻습니다.

## 패키지 규칙

패키지는 도메인으로 먼저 나누고, 도메인 안에서 `domain`, `job`, `infrastructure`로 나눕니다. `settlement`는 예시 도메인입니다.

| 패키지 | 두는 것 | import할 수 없는 것 |
|---|---|---|
| `<도메인>.domain` | 업무 규칙, 저장소 인터페이스 | `java.sql`, 그리고 `java.*`와 `domain` 패키지가 아닌 모든 것 |
| `<도메인>.job` | Job과 Step, 트랜잭션 경계 | `infrastructure` |
| `<도메인>.infrastructure` | `domain` 인터페이스의 구현, SQL, 파일 형식 | `job` |
| `shared`, `BatchApplication` | 특정 도메인과 무관한 코드 | 모든 도메인 |

- 도메인의 클래스는 `domain`, `job`, `infrastructure`나 그 하위 패키지에 둡니다. 도메인 바로 아래나 다른 하위 패키지에 두지 않습니다.
- 도메인 여러 개를 상위 패키지로 묶지 않습니다. `<묶음>.<도메인>.domain`은 검사가 실패합니다.
- 도메인끼리는 참조하지 않습니다. 모든 도메인은 `shared`를 참조할 수 있어요.
- `job`은 `infrastructure`의 구현을 `domain` 인터페이스나 Spring 타입으로 주입받습니다.
- 검사를 피하려고 import 대신 전체 이름을 쓰지 않습니다.

## 도메인 카탈로그

도메인의 용어, 모델, 규칙, 경계는 `docs/<도메인>.md`에 있습니다. [docs/settlement.md](docs/settlement.md)가 예시입니다.

- 도메인 코드를 고치기 전에 카탈로그를 읽습니다. 타입, 필드, 메서드의 이름은 용어 표의 코드 이름을 따릅니다.
- `domain` 패키지의 타입을 추가하거나, 지우거나, 이름을 바꾸면 `## 모델` 표도 바꿉니다. 다르면 `DomainCatalogTest`가 실패합니다.
- 용어의 뜻, 규칙, 읽고 쓰는 데이터가 바뀌면 카탈로그의 그 절도 바꿉니다. 이 내용은 검사가 찾지 못합니다.
- 용어의 뜻이나 업무 규칙을 추측해서 적지 않습니다. 사람에게 묻습니다.

## DB 분리

메타 DB에는 잡 실행 이력을, 업무 DB에는 업무 데이터를 저장합니다.

- 이름 없이 주입하는 `DataSource`와 `PlatformTransactionManager`는 업무 DB의 것입니다.
- 메타 DB의 빈은 `@BatchDataSource`, `@BatchTransactionManager`로만 주입합니다.
- 메타 DB의 빈을 추가하면 `@Bean(defaultCandidate = false)`를 지정합니다.
- 업무 DB에 쓰는 Step은 `.transactionManager(...)`를 지정합니다. 빠뜨리면 Step이 업무 DB 트랜잭션 없이 실행됩니다. `StepTransactionRules`가 이 Step을 찾습니다.
- `StepTransactionRules`의 예외 목록에는 DB에 쓰지 않는 Step만 넣습니다.

## 재시작 규칙

두 DB는 한 트랜잭션으로 묶이지 않습니다. 업무 DB를 커밋한 뒤 메타 DB를 커밋하기 전에 프로세스가 종료될 수 있어요. 그래서 업무 DB에 쓰는 잡은 재시작하면 처음부터 다시 씁니다.

- 대상 범위의 기존 결과를 지우고 다시 씁니다.
- 지우기 전에 입력을 먼저 검증합니다. 입력이 없으면 실패하고 기존 결과를 남깁니다.
- 잡에 `.listener(new OverlappingRunGuard(jobRepository, "<대상 파라미터>"))`를 등록합니다. 대상 파라미터는 지우고 다시 쓸 범위를 정하는 잡 파라미터입니다. 빠뜨리면 같은 범위의 실행 두 개가 동시에 돌 수 있습니다.
- 리더는 `saveState(false)`를 지정합니다.
- 리더는 `fetchSize`를 지정합니다. 빠뜨리면 PostgreSQL에서 조회 결과를 모두 메모리에 올립니다. H2 테스트는 이 문제를 찾지 못합니다. `SettlementJobPostgresqlTest`가 예시입니다.
- 모든 Step에 `allowStartIfComplete(true)`를 지정합니다. 빠뜨리면 재시작이 완료한 Step을 건너뜁니다.
- `JobRules`가 모든 잡에서 `OverlappingRunGuard`, `saveState`, `fetchSize`, `allowStartIfComplete`를 빠뜨린 곳을 찾습니다. `JobBuilder`와 `JdbcCursorItemReaderBuilder`를 쓰는 메서드 안에서 이 설정을 함께 호출합니다.
- `JobRules`는 잡과 리더에서 호출했는지만 봅니다. `saveState(true)`나 잘못된 대상 파라미터는 찾지 못합니다. `JdbcCursorItemReaderBuilder`를 쓰지 않는 리더도 검사하지 않습니다.
- `JobRules`의 예외 목록에는 두 가지만 넣습니다. 업무 DB에 쓰지 않는 잡의 것과, 다른 메서드에서 설정을 호출해 규칙을 지킨 것입니다.
- 새 잡에는 재시작 테스트를 `<도메인>.job`에 둡니다. `SettlementJobTest`가 예시입니다.

## 메모리 규칙

- 건수에 상한이 없는 조회 결과를 `List`로 한꺼번에 읽지 않습니다. 리더와 청크로 나눠 처리하거나, SQL로 집계합니다.
- `SettlementRepository.linesOf`는 예외입니다. 가맹점 하나의 하루치를 `List`로 읽습니다. 지원하는 거래 수는 README의 [큰 가맹점과 힙 크기](README.md#큰-가맹점과-힙-크기)에 있습니다. 새 코드에서 이 방식을 따라 하지 않습니다.
- `OutOfMemoryError`가 나면 힙을 늘리기 전에, 어느 Step이 무엇을 모두 읽는지 먼저 확인합니다.

## 실패했을 때 하면 안 되는 일

- `STARTED`로 남은 실행을 메타 DB를 직접 고쳐서 풀지 않습니다. README의 [강제 종료된 잡 복구](README.md#강제-종료된-잡-복구) 절차를 따라 `recover <실행 ID>`, `restart <실행 ID>`를 씁니다.
- 그 실행의 프로세스가 끝난 것을 확인하기 전에는 `recover`를 실행하지 않습니다. `recover`는 프로세스를 검사하지 않아, 같은 잡이 동시에 두 번 실행될 수 있습니다. 확인할 수 없으면 멈추고 사람에게 알립니다.
- `STARTED` 실행을 한꺼번에 복구하지 않습니다. 실행 ID를 추측하지 않고 하나씩 확인합니다.
- `JobInstanceAlreadyCompleteException`을 피하려고 잡 파라미터를 바꾸거나 덧붙이지 않습니다. 메타 데이터도 지우지 않습니다. 다시 실행할지는 사람이 정합니다.
- 실패를 피하려고 `data` 폴더를 지우지 않습니다. 잡 이력과 업무 데이터가 함께 사라집니다.
- 건너뛸 예외와 skip 한도를 임의로 정하지 않습니다. 사람에게 묻습니다.
- 검사나 테스트를 통과시키려고 검사나 테스트를 지우거나 약하게 만들지 않습니다.

## 검사

| 시점 | 스크립트 | 하는 일 |
|---|---|---|
| `src` 아래 Java 파일을 Write, Edit로 고친 뒤 | `scripts/check-java.sh` | import 규칙, 컴파일, `ArchitectureTest` |
| 작업을 끝내기 전 | `scripts/run-tests.sh` | import 규칙, 전체 테스트 |
| PR | CI | 빌드, smoke test, import 규칙, 훅 테스트, ShellCheck, 검사 파일 변경 경고 |

- Claude Code는 [.claude/settings.json](.claude/settings.json)의 훅으로 위 스크립트를 실행합니다. 다른 도구를 쓰면 직접 실행합니다.
- PostgreSQL 테스트는 Docker가 필요합니다. Docker가 없으면 건너뛰므로, 출력에 `SKIPPED`가 있으면 그 사실을 보고합니다.
- 셸 명령으로 고친 파일에는 수정 시 검사가 실행되지 않습니다. 끝낼 때 검사가 확인합니다.
- `check-java.sh`는 `jq`가 필요합니다.
- `scripts/check-imports.sh`는 `ArchitectureTest`를 보완합니다. `ArchitectureTest`는 `domain`의 `java.sql` 참조를 허용합니다. 컴파일할 때 값으로 바뀌는 상수 참조도 찾지 못해요.
- `check-imports.sh`는 package 문과 import 문만 읽습니다. 전체 이름으로 참조한 상수는 두 검사 모두 찾지 못합니다.
- 패키지 규칙을 바꾸면 `ArchitectureTest`, `check-imports.sh`, `docs/architecture.md`를 함께 바꿉니다.
- 검사를 바꾸면 `scripts/test-hooks.sh`를 실행합니다.

검사를 정하는 파일은 `scripts/`, `.claude/`, `.github/workflows/`, `AGENTS.md`, `CLAUDE.md`, `build.gradle`, `settings.gradle`, `.gitattributes`, `ArchitectureTest`, `BatchApplicationTest`, `DomainCatalogTest`, `JobRules`, `JobRulesTest`, `StepTransactionRules`, `StepTransactionRulesTest`, 그리고 `src/test/java`의 `job` 패키지입니다. `BatchApplicationTest`에는 `JobRules`와 `StepTransactionRules`의 예외 목록이, `job` 패키지에는 재시작 테스트가 있습니다. 실패하는 검사를 통과시키려고 이 파일을 고치지 않습니다. 올바른 변경을 규칙이 막으면, 멈추고 관리자에게 묻습니다. CI는 이 파일을 바꾸는 PR에 경고를 남깁니다.
