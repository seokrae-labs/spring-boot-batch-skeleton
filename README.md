# spring-boot-batch-skeleton
Spring Boot 4 + Spring Batch 6 single-module batch template with domain packages and separated job repository and business databases

도메인별 패키지를 둔 단일 모듈 배치 템플릿입니다. 잡 이력을 담는 메타 DB와 업무 DB를 분리했어요. 예시 도메인으로 [정산](docs/settlement.md)이 들어 있습니다.

| 하려는 일 | 절 |
|---|---|
| 받아서 실행하기 | [빠른 시작](#빠른-시작) |
| 내 프로젝트로 바꾸기 | [템플릿으로 시작하기](#템플릿으로-시작하기) |
| 운영 DB 연결하기 | [운영 DB로 바꾸기](#운영-db로-바꾸기) |
| 다른 템플릿과 비교하기 | [spring-batch-skeleton과의 차이](#spring-batch-skeleton과의-차이) |

## 요구 사항

| 항목 | 내용 |
|---|---|
| JDK | 25. 빌드와 실행에 모두 필요합니다. `java -version`이 25인지 확인하세요 |
| Gradle | 설치하지 않습니다. 저장소의 Gradle Wrapper를 씁니다 |
| git, bash, perl, unzip | 아래 절차와 `scripts/`가 씁니다 |
| Docker | 선택입니다. PostgreSQL 테스트가 씁니다. Docker가 없으면 그 테스트만 건너뛰고, 빌드 출력에 `SKIPPED`를 남깁니다 |
| jq | Claude Code로 작업할 때만 필요합니다. `scripts/check-java.sh`가 씁니다 |

## 빠른 시작

```bash
git clone https://github.com/seokrae-labs/spring-boot-batch-skeleton.git
cd spring-boot-batch-skeleton
./gradlew build
java -jar build/libs/spring-boot-batch-skeleton.jar --spring.profiles.active=local --spring.batch.job.name=settlementJob soldDate=2026-04-01
```

`status: [COMPLETED]` 로그가 나오고 `reports/2026-04-01/`에 파일이 생기면 성공입니다. `local` 프로필은 로컬 DB에 테이블과 예시 데이터를 만듭니다. 같은 명령을 다시 실행하면 Spring Batch가 완료한 실행이라서 거절합니다.

## 템플릿으로 시작하기

아래 순서대로 합니다. 명령은 모두 저장소 루트에서 실행합니다.

1. [복제](#1-복제)
2. [프로젝트 이름 바꾸기](#2-프로젝트-이름-바꾸기)
3. [패키지 이름 바꾸기](#3-패키지-이름-바꾸기)
4. [정산 지우기](#4-정산-지우기) (정산을 남기면 건너뜁니다)
5. [도메인 추가하기](#5-도메인-추가하기)
6. [문서와 에이전트 지침 고치기](#6-문서와-에이전트-지침-고치기)

### 1. 복제

```bash
git clone --depth 1 https://github.com/seokrae-labs/spring-boot-batch-skeleton.git my-batch
cd my-batch
rm -rf .git
git init -b main
git add -A
git commit -m "chore: start from spring-boot-batch-skeleton"
```

GitHub 저장소에 **Use this template** 버튼이 보이면, 버튼으로 새 저장소를 만들고 복제해도 됩니다. 버튼으로 만들면 저장소 설정은 복사되지 않아요. `main` 보호 규칙(CI의 `build` 통과 필수)은 새로 설정합니다.

### 2. 프로젝트 이름 바꾸기

jar 이름이 바뀝니다. `NAME`을 원하는 이름으로 바꿔 실행합니다.

```bash
NAME=my-batch
git grep -lz 'spring-boot-batch-skeleton' -- settings.gradle scripts README.md \
  | xargs -0 perl -pi -e "s/(?<!seokrae-labs\/)spring-boot-batch-skeleton/$NAME/g"
```

`LICENSE`의 저작권자는 직접 고칩니다.

### 3. 패키지 이름 바꾸기

`NEW`를 원하는 패키지로 바꿔 실행합니다. `com.example.batch`의 하위 패키지는 쓸 수 없어요.

```bash
NEW=com.acme.billing
NEW_DIR=$(echo "$NEW" | tr . /)
git grep -lz 'com\.example\.batch' | xargs -0 perl -pi -e "s/com\\.example\\.batch/$NEW/g"
git grep -lz 'com/example/batch' | xargs -0 perl -pi -e "s#com/example/batch#$NEW_DIR#g"
for source in src/main/java src/test/java; do
  mkdir -p "$source/$NEW_DIR"
  git mv "$source"/com/example/batch/* "$source/$NEW_DIR"/
done
find src -type d -empty -delete
./gradlew build
git add -A
git commit -m "chore: rename project and package"
```

이 명령은 README의 경로와 패키지 이름도 함께 바꿉니다. 검사 스크립트와 `ArchitectureTest`는 `@SpringBootApplication` 클래스의 패키지를 읽으므로 고치지 않아요.

### 4. 정산 지우기

정산에 속한 코드, 테스트, 문서, 테이블, 의존성을 지웁니다.

```bash
git rm -r -q src/main/java/com/example/batch/settlement src/test/java/com/example/batch/settlement
git rm -q docs/settlement.md src/main/resources/schema.sql src/main/resources/data.sql
perl -ni -e 'print unless /jackson/' build.gradle gradle/libs.versions.toml
perl -ni -e 'print unless m{^/reports/$}' .gitignore
rm -rf reports data
./gradlew build
```

- `jackson-databind`는 정산리포트만 씁니다. 새 도메인이 JSON을 쓰면 남깁니다.
- PostgreSQL 드라이버와 Testcontainers 의존성은 남깁니다. 운영 DB가 PostgreSQL이 아니면, 그 DB의 드라이버와 Testcontainers 모듈로 바꿉니다.
- `rm -rf reports data`는 정산을 실행해 만든 로컬 리포트와 로컬 DB를 지웁니다.
- 설정 값 `settlement.*`는 `application.yml`에 없습니다. 고칠 곳이 없어요.
- `BatchApplication`, `shared`, `BatchApplicationTest`, `ArchitectureTest`, `DomainCatalogTest`는 정산을 참조하지 않습니다.
- `scripts/smoke-test.sh`는 정산 잡을 실행합니다. 잡을 추가한 뒤 [스모크 테스트를 바꿔야](#스모크-테스트-바꾸기) CI가 통과합니다.

### 5. 도메인 추가하기

예시로 `point` 도메인을 만듭니다. `pointJob`은 주문일 하루의 주문마다 적립 포인트를 저장해요. 이름과 내용을 자기 업무로 바꿔 씁니다.

| 패키지 | 두는 것 |
|---|---|
| `point.domain` | 업무 규칙, 저장소 인터페이스. `java.*`와 `domain` 패키지만 import합니다 |
| `point.job` | Job과 Step, 트랜잭션 경계 |
| `point.infrastructure` | `domain` 인터페이스의 구현, SQL |

지켜야 할 규칙은 다음과 같습니다. 이유는 [docs/architecture.md](docs/architecture.md#db-분리)에 있습니다.

- 업무 DB에 쓰는 Step은 `.transactionManager(...)`를 지정합니다.
- 다시 실행하면 대상 범위의 결과를 지우고 처음부터 씁니다. 지우기 전에 입력을 검증합니다.
- 잡에 `OverlappingRunGuard`를 등록하고, 대상 범위를 정하는 파라미터를 넘깁니다.
- 리더는 `fetchSize`를 지정합니다. PostgreSQL 드라이버는 이 값이 없으면 조회 결과를 모두 메모리에 올립니다.
- 저장소 인터페이스가 하루치 전체를 `List`로 돌려주지 않게 합니다. 건수가 많으면 메모리가 부족해집니다.
- 리더는 `saveState(false)`, 모든 Step은 `allowStartIfComplete(true)`를 지정합니다.
- `transactionManager`, `OverlappingRunGuard`, `fetchSize`, `saveState`, `allowStartIfComplete`를 빠뜨리면 `BatchApplicationTest`가 실패합니다.
- 새 잡에는 재시작 테스트를 `<도메인>.job`에 둡니다.
- 도메인의 클래스는 위 표의 세 패키지나 그 하위 패키지에 둡니다. 다른 패키지에 두면 검사가 실패합니다.
- 클래스 이름과 빈 이름은 모든 도메인에서 겹치지 않게 짓습니다.
- `domain` 패키지의 타입은 모두 `docs/<도메인>.md`의 `## 모델` 표에 적습니다. 표와 코드가 다르면 `DomainCatalogTest`가 실패합니다.

먼저 도메인의 카탈로그를 씁니다. 업무 담당자와 용어, 규칙, 경계를 맞춘 뒤 그 이름으로 코드를 만듭니다.

**새 파일** `docs/point.md`

```markdown
# 포인트 도메인

주문일 하루의 주문마다 적립 포인트를 계산해 저장합니다.

## 용어

| 용어 | 코드 이름 | 뜻 |
|---|---|---|
| 주문 | `Order` | 포인트를 적립할 구매 한 건 |
| 주문일 | `orderDate` | 적립의 기준 날짜 |
| 포인트 | `Point` | 주문 한 건의 적립 결과 |

## 모델

| 타입 | 역할 | 설명 |
|---|---|---|
| `Point` | 애그리거트 | 식별자는 `orderId`. 주문으로만 만든다 |
| `Order` | 입력 | 적립할 주문 |
| `PointRepository` | 저장소 인터페이스 | 주문을 세고, 포인트를 저장하고 지운다 |

## 규칙

| 규칙 | 지키는 곳 |
|---|---|
| 포인트는 주문 금액을 100으로 나누고 나머지를 버린 값이다 | `Point.of` |
| 주문 한 건의 포인트는 하나다 | `order_points` 테이블의 기본 키 |
| 주문이 없는 주문일은 적립하지 않고 기존 포인트를 남긴다 | `verifyOrdersStep` |

## 경계

| 데이터 | 포인트가 하는 일 |
|---|---|
| `orders` 테이블 | 읽기만 한다 |
| `order_points` 테이블 | 주문일 단위로 지우고 다시 쓴다 |
```

**새 파일** `src/main/java/com/example/batch/point/domain/Order.java`

```java
package com.example.batch.point.domain;

import java.time.LocalDate;

public record Order(String orderId, long amount, LocalDate orderedOn) {
}
```

**새 파일** `src/main/java/com/example/batch/point/domain/Point.java`

```java
package com.example.batch.point.domain;

import java.time.LocalDate;

public record Point(String orderId, LocalDate orderDate, long points) {

    public static Point of(Order order) {
        return new Point(order.orderId(), order.orderedOn(), order.amount() / 100);
    }
}
```

**새 파일** `src/main/java/com/example/batch/point/domain/PointRepository.java`

```java
package com.example.batch.point.domain;

import java.time.LocalDate;
import java.util.List;

public interface PointRepository {

    long countOrders(LocalDate orderDate);

    int deleteByOrderDate(LocalDate orderDate);

    void saveAll(List<? extends Point> points);
}
```

**새 파일** `src/main/java/com/example/batch/point/infrastructure/JdbcPointRepository.java`

```java
package com.example.batch.point.infrastructure;

import com.example.batch.point.domain.Point;
import com.example.batch.point.domain.PointRepository;
import java.time.LocalDate;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPointRepository implements PointRepository {

    private final JdbcTemplate jdbcTemplate;

    JdbcPointRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public long countOrders(LocalDate orderDate) {
        return jdbcTemplate.queryForObject(
                "select count(*) from orders where ordered_on = ?", Long.class, orderDate);
    }

    @Override
    public int deleteByOrderDate(LocalDate orderDate) {
        return jdbcTemplate.update("delete from order_points where ordered_on = ?", orderDate);
    }

    @Override
    public void saveAll(List<? extends Point> points) {
        jdbcTemplate.batchUpdate(
                "insert into order_points (order_id, ordered_on, points) values (?, ?, ?)",
                points.stream()
                        .map(point -> new Object[] {point.orderId(), point.orderDate(), point.points()})
                        .toList());
    }
}
```

**새 파일** `src/main/java/com/example/batch/point/infrastructure/OrderReaderConfig.java`

```java
package com.example.batch.point.infrastructure;

import com.example.batch.point.domain.Order;
import java.time.LocalDate;
import javax.sql.DataSource;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.infrastructure.item.ItemStreamReader;
import org.springframework.batch.infrastructure.item.database.builder.JdbcCursorItemReaderBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class OrderReaderConfig {

    @Bean
    @StepScope
    ItemStreamReader<Order> orderReader(
            DataSource dataSource, @Value("#{jobParameters['orderDate']}") LocalDate orderDate) {
        return new JdbcCursorItemReaderBuilder<Order>()
                .name("orderReader")
                .dataSource(dataSource)
                .sql("select order_id, amount, ordered_on from orders where ordered_on = ? order by order_id")
                .queryArguments(orderDate)
                .rowMapper((rs, rowNumber) -> new Order(
                        rs.getString("order_id"),
                        rs.getLong("amount"),
                        rs.getObject("ordered_on", LocalDate.class)))
                .fetchSize(1000)
                .saveState(false)
                .build();
    }
}
```

**새 파일** `src/main/java/com/example/batch/point/job/PointJobConfig.java`

```java
package com.example.batch.point.job;

import com.example.batch.point.domain.Order;
import com.example.batch.point.domain.Point;
import com.example.batch.point.domain.PointRepository;
import com.example.batch.shared.batch.OverlappingRunGuard;
import java.time.LocalDate;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.job.parameters.DefaultJobParametersValidator;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.core.step.tasklet.Tasklet;
import org.springframework.batch.infrastructure.item.ItemStreamReader;
import org.springframework.batch.infrastructure.repeat.RepeatStatus;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
class PointJobConfig {

    @Bean
    Job pointJob(JobRepository jobRepository, Step verifyOrdersStep, Step clearPointsStep, Step earnPointsStep) {
        return new JobBuilder("pointJob", jobRepository)
                .validator(new DefaultJobParametersValidator(new String[] {"orderDate"}, new String[0]))
                .listener(new OverlappingRunGuard(jobRepository, "orderDate"))
                .start(verifyOrdersStep)
                .next(clearPointsStep)
                .next(earnPointsStep)
                .build();
    }

    @Bean
    Step verifyOrdersStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            Tasklet verifyOrdersTasklet) {
        return new StepBuilder("verifyOrdersStep", jobRepository)
                .tasklet(verifyOrdersTasklet)
                .transactionManager(transactionManager)
                .allowStartIfComplete(true)
                .build();
    }

    @Bean
    Step clearPointsStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            Tasklet clearPointsTasklet) {
        return new StepBuilder("clearPointsStep", jobRepository)
                .tasklet(clearPointsTasklet)
                .transactionManager(transactionManager)
                .allowStartIfComplete(true)
                .build();
    }

    @Bean
    Step earnPointsStep(
            JobRepository jobRepository,
            PlatformTransactionManager transactionManager,
            ItemStreamReader<Order> orderReader,
            PointRepository pointRepository,
            @Value("${point.chunk-size:100}") int chunkSize) {
        return new StepBuilder("earnPointsStep", jobRepository)
                .<Order, Point>chunk(chunkSize)
                .transactionManager(transactionManager)
                .reader(orderReader)
                .processor(Point::of)
                .writer(chunk -> pointRepository.saveAll(chunk.getItems()))
                .allowStartIfComplete(true)
                .build();
    }

    @Bean
    @StepScope
    Tasklet verifyOrdersTasklet(
            PointRepository pointRepository, @Value("#{jobParameters['orderDate']}") LocalDate orderDate) {
        return (contribution, chunkContext) -> {
            if (pointRepository.countOrders(orderDate) == 0) {
                throw new IllegalStateException("적립할 주문이 없습니다: 주문일 " + orderDate);
            }
            return RepeatStatus.FINISHED;
        };
    }

    @Bean
    @StepScope
    Tasklet clearPointsTasklet(
            PointRepository pointRepository, @Value("#{jobParameters['orderDate']}") LocalDate orderDate) {
        return (contribution, chunkContext) -> {
            contribution.incrementWriteCount(pointRepository.deleteByOrderDate(orderDate));
            return RepeatStatus.FINISHED;
        };
    }
}
```

**덧붙임** `src/main/resources/schema.sql` (파일이 없으면 만듭니다)

```sql
create table if not exists orders (
    order_id   varchar(64) primary key,
    amount     bigint      not null,
    ordered_on date        not null
);

create table if not exists order_points (
    order_id   varchar(64) primary key,
    ordered_on date        not null,
    points     bigint      not null
);
```

**덧붙임** `src/main/resources/data.sql` (파일이 없으면 만듭니다. 로컬에서 쓰는 예시 데이터입니다)

```sql
merge into orders t
using (values
    ('O001', 10000, date '2026-04-01'),
    ('O002', 25000, date '2026-04-01')
) as s (order_id, amount, ordered_on)
on t.order_id = s.order_id
when not matched then
    insert (order_id, amount, ordered_on)
    values (s.order_id, s.amount, s.ordered_on);
```

**새 파일** `src/test/java/com/example/batch/point/job/PointJobTest.java`

```java
package com.example.batch.point.job;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecution;
import org.springframework.batch.core.job.parameters.JobParameters;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.batch.core.step.ListableStepLocator;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:point-job",
    "batch.job-repository.datasource.url=jdbc:h2:mem:point-job-repository",
    "point.chunk-size=1"
})
class PointJobTest {

    @Autowired
    private Job pointJob;

    @Autowired
    private JobOperator jobOperator;

    @Autowired
    private JdbcClient jdbcClient;

    @Test
    void restartsWithoutGapOrDuplicate() throws Exception {
        jdbcClient.sql("insert into order_points values ('O002', date '2026-01-01', 1)").update();
        JobParameters parameters = new JobParametersBuilder()
                .addString("orderDate", "2026-04-01")
                .toJobParameters();
        JobExecution failed = jobOperator.start(pointJob, parameters);
        assertThat(failed.getStatus()).isEqualTo(BatchStatus.FAILED);
        assertThat(savedIds()).containsExactly("O001");
        jdbcClient.sql("delete from order_points where ordered_on = date '2026-01-01'").update();

        JobExecution restarted = jobOperator.start(pointJob, parameters);

        assertThat(restarted.getStatus()).isEqualTo(BatchStatus.COMPLETED);
        assertThat(savedIds()).containsExactly("O001", "O002");
    }

    @Test
    void everyStepRunsAgainOnRestart() {
        ListableStepLocator steps = (ListableStepLocator) pointJob;

        assertThat(steps.getStepNames())
                .isNotEmpty()
                .allSatisfy(name -> assertThat(steps.getStep(name).isAllowStartIfComplete()).isTrue());
    }

    private List<String> savedIds() {
        return jdbcClient.sql("select order_id from order_points where ordered_on = date '2026-04-01' order by order_id")
                .query(String.class)
                .list();
    }
}
```

빌드하고 실행합니다. `status: [COMPLETED]` 로그가 나오면 성공입니다. 새 테이블은 이미 만든 로컬 DB에도 생깁니다. 이미 있는 테이블의 컬럼을 바꿨을 때만 `data` 폴더를 지웁니다.

```bash
./gradlew build
java -jar build/libs/spring-boot-batch-skeleton.jar --spring.profiles.active=local --spring.batch.job.name=pointJob orderDate=2026-04-01
```

#### 스모크 테스트 바꾸기

정산을 지웠으면 `scripts/smoke-test.sh` 위쪽의 일곱 변수를 새 잡의 값으로 바꿉니다. 정산을 남겼으면 바꾸지 않아도 됩니다. 아래 명령은 `pointJob`의 값으로 바꿉니다.

```bash
perl -0pi -e 's/^job_name=.*$/job_name=pointJob/m;
  s/^success_parameter=.*$/success_parameter=orderDate=2026-04-01/m;
  s/^failure_parameter=.*$/failure_parameter=orderDate=2026-01-01/m;
  s/^fix_failure_sql="[^"]*"/fix_failure_sql="insert into orders values (\x27SMOKE\x27, 10000, date \x272026-01-01\x27)"/m;
  s/^stop_parameter=.*$/stop_parameter=orderDate=2026-02-01/m;
  s/^stop_step=.*$/stop_step=earnPointsStep/m;
  s/^fill_stop_sql="[^"]*"/fill_stop_sql="insert into orders select \x27STOP\x27 || x, 10000, date \x272026-02-01\x27 from system_range(1, 50000)"/m' scripts/smoke-test.sh
scripts/smoke-test.sh
```

| 변수 | 값의 조건 |
|---|---|
| `job_name` | 필수 파라미터를 검사하는 잡 이름 |
| `success_parameter` | `data.sql`의 데이터로 `COMPLETED`가 되는 파라미터 |
| `failure_parameter` | 입력이 없어 `FAILED`가 되는 파라미터 |
| `fix_failure_sql` | 실패한 실행이 재시작에 성공하도록 업무 DB에 입력을 넣는 SQL |
| `stop_parameter` | SIGTERM으로 멈출 실행의 파라미터 |
| `stop_step` | SIGTERM을 보낼 때 실행 중인 청크 Step의 이름 |
| `fill_stop_sql` | `stop_step`이 몇 초 넘게 걸리도록 업무 DB에 입력을 많이 넣는 SQL |

### 6. 문서와 에이전트 지침 고치기

빌드와 실행에는 영향이 없지만, 남겨 두면 문서가 코드와 달라집니다.

- `README.md`를 자기 프로젝트 설명으로 바꿉니다. 정산을 지웠으면 `settlementJob` 절과 정산 언급을 지웁니다.
- `docs/architecture.md`의 패키지 구조, DB 표, Step 표를 새 도메인으로 바꿉니다. 정산을 지웠으면 `settlement.md` 링크도 지웁니다.
- `AGENTS.md`의 `settlement` 예시와 `SettlementJobTest`를 새 도메인의 이름으로 바꿉니다. 정산을 지웠으면 `SettlementJobPostgresqlTest` 언급과 메모리 규칙의 `SettlementRepository.linesOf` 예외도 지웁니다.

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

`spring.batch.job.enabled=false`이면 잡을 실행하지 않으므로 이름도 검사하지 않습니다. `recover`와 `restart`는 잡 이름을 받지 않습니다. 실행 ID로 잡을 찾아요.

## 종료 코드

| 종료 코드 | 상황 |
|---|---|
| `0` | 잡이 `COMPLETED`. `recover` 성공 |
| `1` | 시작 오류. 잡 이름 없음, 없는 잡 이름, 필수 파라미터 누락, 이미 완료한 실행, DB 접속 실패 같은 예외. `recover`와 `restart`의 거절 |
| `4` | 잡이 `STOPPED` |
| `5` | 잡이 `FAILED` |
| `143` | SIGTERM을 받아 종료. 잡의 상태는 [메타 DB에서 확인](#sigterm으로-종료하기)합니다 |

- `4`와 `5`는 Spring Boot의 `JobExecutionExitCodeGenerator`가 `BatchStatus`의 순번으로 정합니다.
- `1`의 원인은 로그의 예외 메시지로 구분합니다.
- `restart`의 종료 코드는 다시 실행한 잡의 결과를 따릅니다.
- `0`, `1`, `5`, `143`은 `scripts/smoke-test.sh`가 실제 jar로 검사합니다.

## settlementJob 실행

매출일 하루를 정산합니다. `soldDate`는 필수입니다. 처음 실행하면 업무 DB에 예시 데이터가 생겨요. `2026-04-01`의 거래 4건을 정산합니다.

```bash
./gradlew build
java -jar build/libs/spring-boot-batch-skeleton.jar --spring.profiles.active=local --spring.batch.job.name=settlementJob soldDate=2026-04-01
```

Gradle로 바로 실행할 수도 있습니다.

```bash
./gradlew bootRun --args='--spring.profiles.active=local --spring.batch.job.name=settlementJob soldDate=2026-04-01'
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
| 실패한 실행의 재시작 | 같은 파라미터로 다시 실행하거나 `restart <실행 ID>`를 씁니다. 하루치를 처음부터 다시 정산합니다 |
| 강제 종료된 실행 | [강제 종료된 잡 복구](#강제-종료된-잡-복구)를 따릅니다 |
| 완료한 매출일의 재정산 | 새 파라미터를 덧붙입니다. 예: `soldDate=2026-04-01 run=2`. 이전에 쓰지 않은 값을 씁니다. 그 매출일의 다른 실행이 끝난 뒤에 실행합니다 |

완료한 파라미터로 다시 실행하면 Spring Batch가 실행을 거절합니다.

같은 매출일의 실행이 끝나지 않았으면, `run`을 덧붙인 실행도 정산을 지우기 전에 실패합니다(종료 코드 5). 로그의 `has not ended in job execution [12]`에서 막고 있는 실행 ID를 확인합니다. 앞 실행이 돌고 있으면 끝날 때까지 기다립니다. 프로세스가 이미 끝났으면 [복구](#강제-종료된-잡-복구)한 뒤 다시 실행합니다.

| 설정 | 기본값 | 뜻 |
|---|---|---|
| `settlement.chunk-size` | `100` | 한 트랜잭션에서 정산하는 거래 수 |
| `settlement.holidays` | 없음 | 지급일 계산에서 뺄 휴일. 예: `2026-05-05,2026-05-25` |
| `settlement.report-dir` | `reports` | 정산리포트를 쓰는 폴더. 상대 경로는 실행한 폴더가 기준입니다 |

### 큰 가맹점과 힙 크기

`exportReportStep`은 가맹점 하나의 하루치 정산을 모두 메모리에 올려 리포트를 씁니다. 필요한 힙은 하루 거래가 가장 많은 가맹점이 정합니다. 아래는 가맹점 하나로 잰 값입니다(PostgreSQL 17, 2026-12-25).

| 가맹점 하나의 하루 거래 | 힙 256MB | 힙 512MB |
|---|---|---|
| 300,000건 | 성공 | 재지 않음 |
| 700,000건 | `OutOfMemoryError`로 실패 | 성공 |

힙이 부족하면 잡이 `exportReportStep`에서 실패합니다. 정산은 이미 저장했고, 이전 리포트도 그대로 남아요. 힙을 늘려 같은 파라미터로 다시 실행합니다.

```bash
java -Xmx512m -jar build/libs/spring-boot-batch-skeleton.jar --spring.batch.job.name=settlementJob soldDate=2026-04-01
```

힙을 늘려도 부족하면, 상세를 나눠 읽으면서 JSON을 쓰도록 바꿔야 합니다.

## 로그

잡이 실행되는 동안의 로그에는 `[잡 이름 실행 ID]`가 붙습니다. `recover`와 `restart`에 넘길 실행 ID를 로그에서 찾을 수 있습니다. 모든 잡에 자동으로 적용됩니다. 잡 실행 전후의 로그와 다른 스레드의 로그에는 붙지 않습니다. 자세한 내용은 [docs/architecture.md의 로그 절](docs/architecture.md#로그)에 있습니다.

## SIGTERM으로 종료하기

잡을 실행하는 동안 SIGTERM을 받으면, 애플리케이션은 잡을 멈추고 상태를 메타 DB에 저장한 뒤 종료합니다. 컨테이너를 내릴 때나 `kill <PID>`를 실행할 때가 여기에 속합니다.

1. 실행 중인 Step은 처리하던 청크나 Tasklet 호출 한 번을 끝내고 멈춥니다.
2. 잡은 `STOPPED`로 저장됩니다. 같은 파라미터로 다시 실행하거나 `restart <실행 ID>`를 실행하면 처음부터 다시 처리합니다. `recover`는 필요 없습니다.
3. 프로세스는 종료 코드 143으로 끝납니다. 멈추는 사이에 잡이 끝나면 상태는 `COMPLETED`나 `FAILED`이고, 종료 코드는 그대로 143입니다.

- 기다리는 한도는 30초입니다. `SPRING_LIFECYCLE_TIMEOUTPERSHUTDOWNPHASE`로 바꿉니다. 예: `60s`
- 한도 안에 멈추지 못하면 프로세스를 끝냅니다. 실행은 `STARTED`로 남으므로 [복구](#강제-종료된-잡-복구)합니다.
- 스케줄러나 컨테이너가 SIGTERM 뒤에 SIGKILL을 보내기까지의 시간은 이 한도보다 길게 잡습니다.
- 멈춘 `settlementJob`의 매출일에는 정산이 일부만 있을 수 있습니다. 다시 실행할 때까지 그 매출일의 정산을 쓰지 않습니다.

## 강제 종료된 잡 복구

`kill -9`, 메모리 부족, 서버 장애로 프로세스가 끝나거나 SIGTERM의 대기 한도를 넘기면 실행이 `STARTED`로 남습니다. 이때 같은 파라미터로 실행하면 Spring Batch가 거절해요. `recover`로 실행을 `FAILED`로 바꾼 뒤 `restart`로 다시 실행합니다.

> [!WARNING]
> `recover`를 실행하기 전에 그 실행의 프로세스가 끝났는지 먼저 확인하세요. `recover`는 프로세스가 살아 있는지 검사하지 않습니다. 실행 중인 잡을 `recover`하고 `restart`하면 같은 잡이 동시에 두 번 실행됩니다.

다음 조건을 모두 만족하는 실행만 복구합니다.

- 그 실행을 돌리던 프로세스가 끝났습니다. DB의 `STARTED`만으로는 끝난 실행과 실행 중인 실행을 구별하지 못합니다.
- 메타 DB를 여러 서버가 함께 쓰면, 모든 서버에서 확인했습니다.
- 넘기는 실행 ID의 잡 이름과 파라미터가 끝난 프로세스의 것과 같습니다. 같은 잡이라도 파라미터가 다른 실행은 정상 실행 중일 수 있어요.

`STARTED`인 실행을 한꺼번에 복구하지 않습니다. 실행 ID를 하나씩 확인합니다.

### 절차

명령은 처음 실행했던 폴더에서, 같은 DB 설정과 `settlement.*` 설정으로 실행합니다. 이 설정은 잡 이력에 저장되지 않습니다.

1. 끝난 프로세스의 로그에서 실행 ID를 찾습니다. `[settlementJob 12]`이면 `12`입니다. 로그가 없으면 메타 DB에서 [실행을 조회](#실행-id-조회)합니다. 실행 ID는 1씩 늘지 않을 수 있으므로 추측하지 않습니다.
2. 프로세스가 끝났는지 확인합니다. 아래 명령의 출력에 그 실행의 잡 이름과 파라미터를 가진 프로세스가 없어야 합니다.

   ```bash
   ps -ef | grep -E '[j]ava .*(spring-boot-batch-skeleton|BatchApplication)'
   ```

3. 실행을 복구합니다. 종료 코드 0이면 성공입니다.

   ```bash
   java -jar build/libs/spring-boot-batch-skeleton.jar recover 12
   ```

4. 다시 실행합니다. 종료 코드는 잡 결과를 따릅니다.

   ```bash
   java -jar build/libs/spring-boot-batch-skeleton.jar restart 12
   ```

`restart`는 새 실행 ID를 만듭니다. 다시 실행한 잡도 강제로 종료되면, 새 ID로 1번부터 다시 합니다.

| 명령 | 받는 실행 | 그 밖의 경우 |
|---|---|---|
| `recover` | `STARTING`, `STARTED`, `STOPPING` | 아무것도 바꾸지 않고 종료 코드 1 |
| `restart` | `FAILED`, `STOPPED` | `COMPLETED`나 실행 중이면 종료 코드 1 |

`restart`는 넘긴 실행과 같은 잡 파라미터의 마지막 실행 상태로 판단합니다. 없는 실행 ID를 넘기면 종료 코드 1로 끝납니다.

### 실행 ID 조회

메타 DB에서 다음 SQL을 실행합니다.

```sql
select e.job_execution_id, i.job_name, e.status, e.start_time, p.parameter_name, p.parameter_value
from batch_job_execution e
join batch_job_instance i on i.job_instance_id = e.job_instance_id
left join batch_job_execution_params p on p.job_execution_id = e.job_execution_id
where e.status in ('STARTING', 'STARTED', 'STOPPING')
order by e.job_execution_id;
```

로컬 H2 메타 DB는 jar에 든 H2의 셸로 조회합니다. H2 파일 DB는 한 프로세스만 열 수 있으므로, 잡이 실행 중이면 접속에 실패합니다.

```bash
unzip -oj build/libs/spring-boot-batch-skeleton.jar 'BOOT-INF/lib/h2-*.jar' -d build/h2
java -cp "build/h2/*" org.h2.tools.Shell -url jdbc:h2:file:./data/job-repository -user sa -password ""
```

## 데이터베이스

잡 실행 이력은 메타 DB에, 업무 데이터는 업무 DB에 저장합니다. 로컬에서는 H2 파일 DB 두 개를 씁니다. 따로 설치할 것이 없고, 프로세스를 다시 실행해도 잡 이력이 남아요.

| 구분 | 설정 | 로컬 파일 |
|---|---|---|
| 메타 DB | `batch.job-repository.datasource.*` | `data/job-repository.mv.db` |
| 업무 DB | `spring.datasource.*` | `data/business.mv.db` |

- 파일은 애플리케이션이 DB에 처음 접속할 때 생깁니다. 처음부터 다시 시작하려면 `data` 폴더를 지웁니다.
- 경로는 실행한 폴더를 기준으로 합니다. 다른 폴더에서 실행하면 다른 DB를 씁니다.
- `local` 프로필 없이 시작하면 테이블을 만들지 않습니다. 테이블이 없는 로컬 DB에서는 `Table "BATCH_JOB_INSTANCE" not found`로 실패합니다.
- 로컬 DB 파일 하나는 한 번에 한 프로세스만 열 수 있습니다.
- `local` 프로필로 시작할 때마다 메타 DB에 메타 테이블을 만들고, 업무 DB에 `schema.sql`과 `data.sql`을 실행합니다. 없는 테이블과 예시 행만 만듭니다. 이미 있는 테이블과 행은 고치지 않아요. 스키마를 바꿨으면 `data` 폴더를 지웁니다.

## 운영 DB로 바꾸기

아래는 PostgreSQL의 예입니다. PostgreSQL 드라이버는 `build.gradle`에 들어 있습니다. H2 의존성은 테스트와 로컬 실행이 쓰므로 남깁니다.

다른 DB를 쓰면 그 DB의 드라이버로 바꿉니다. 드라이버가 리더의 `fetchSize`대로 나눠 읽는지도 확인합니다. 따로 설정해야 하는 드라이버가 있습니다.

1. 메타 DB에 메타 테이블을 만듭니다. 스크립트는 `spring-batch-core` jar의 `org/springframework/batch/core/schema-postgresql.sql`입니다. 다른 DB는 `schema-<db>.sql`을 씁니다.

   ```bash
   ./gradlew build
   unzip -oj build/libs/spring-boot-batch-skeleton.jar 'BOOT-INF/lib/spring-batch-core-*.jar' -d build/batch
   unzip -p build/batch/spring-batch-core-*.jar org/springframework/batch/core/schema-postgresql.sql > build/schema-postgresql.sql
   ```

2. 업무 DB에 업무 테이블을 만듭니다. `schema.sql`을 운영 DB의 문법에 맞춰 적용합니다. `data.sql`은 예시 데이터라서 넣지 않습니다.
3. 접속 정보를 환경 변수로 덮어씁니다.

| 환경 변수 | 값 |
|---|---|
| `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | 업무 DB 접속 정보 |
| `BATCH_JOBREPOSITORY_DATASOURCE_URL`, `BATCH_JOBREPOSITORY_DATASOURCE_USERNAME`, `BATCH_JOBREPOSITORY_DATASOURCE_PASSWORD` | 메타 DB 접속 정보 |

> [!WARNING]
> 운영에서 `local` 프로필을 켜지 마세요. 켜면 운영 업무 DB에 `schema.sql`과 `data.sql`의 예시 데이터를 넣으려고 시도합니다.

## AI 코딩 에이전트

[AGENTS.md](AGENTS.md)에 에이전트가 따르는 저장소 규칙이 있습니다. `CLAUDE.md`는 `AGENTS.md`를 가져옵니다.

| 훅 시점 | 스크립트 | 하는 일 |
|---|---|---|
| `src` 아래 Java 파일을 Write, Edit로 고친 뒤 | `scripts/check-java.sh` | import 규칙, 컴파일, `ArchitectureTest` |
| 작업을 끝내기 전 | `scripts/run-tests.sh` | import 규칙, 전체 테스트 |

- Claude Code는 `.claude/settings.json`의 훅으로 두 스크립트를 실행합니다. 다른 도구를 쓰면 직접 실행합니다.
- `check-java.sh`는 `jq`가 필요합니다. `jq`가 없으면 수정 시 검사가 실행되지 않고 메시지만 남습니다.
- `scripts/`, `.claude/`, `build.gradle` 같은 검사 파일을 바꾸는 PR에는 CI가 경고를 남깁니다. 정산을 지우는 PR도 `build.gradle`과 `scripts/smoke-test.sh`를 바꾸므로 경고가 생깁니다.
- `BatchApplicationTest`와 `src/test/java`의 `job` 패키지를 바꾸는 PR에도 경고가 생깁니다. 새 잡의 테스트를 추가하는 PR도 같습니다.

## spring-batch-skeleton과의 차이

[spring-batch-skeleton](https://github.com/seokrae-labs/spring-batch-skeleton)은 같은 조직의 멀티 모듈 템플릿입니다. 아래 표의 오른쪽 열은 그 저장소 README의 설명입니다(2026-12-24 확인).

| 항목 | 이 저장소 | spring-batch-skeleton |
|---|---|---|
| 빌드 단위 | Gradle 모듈 하나, 도메인별 패키지 | `batch-core`, `batch-db-*`, `batch-job-*`, `batch-launcher-*` 모듈 |
| 의존 방향 검사 | `ArchitectureTest`, `check-imports.sh` | Gradle 빌드 설정(`buildSrc`)이 모듈 이름과 의존 방향을 검사 |
| Spring Boot | 애플리케이션 전체 | `batch-launcher-*`에만 |
| 실행 방법 | 실행 jar 하나 | 실행 jar, 또는 잡 그룹별 `CommandLineJobOperator` |
| 로컬 DB | H2 파일 DB. 잡 이력이 남습니다 | H2 메모리 DB가 기본. 프로세스가 끝나면 사라집니다 |
| `recover` 성공의 종료 코드 | `0` | `1` (`CommandLineJobOperator`) |

고르는 기준은 다음과 같습니다.

- 도메인 하나나 몇 개로 시작하고, 파일 수가 적은 구조를 원하면 이 저장소를 씁니다.
- 잡 그룹 사이의 의존을 모듈 경계로 막아야 하면 spring-batch-skeleton을 씁니다.
- 업무 DB가 여러 개이거나, 잡 그룹마다 따로 실행해야 해도 spring-batch-skeleton을 씁니다.
