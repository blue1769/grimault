# 기간 단위 수입·지출 집계 (Find Period Reports)

## 개요

지출 및 수입의 기간 단위 집계 조회 시 요청한 조회 기간과 집계 단위에 따라 Repository를 호출하고, 반환된 기간별 집계 결과를 응답 모델로 변환한다.

Repository가 반환한 기간 순서와 집계 금액을 유지하며, 시작일과 종료일이 동일한 조회는 허용하고 유효하지 않은 날짜 범위는 거부한다.

## 테스트 대상

- `ReportService.findExpensesByPeriod()`
- `ReportService.findIncomeByPeriod()`

## 테스트 시나리오

### 1. 수입과 지출에 해당하는 분개 유형 및 집계 단위로 조회하고 응답을 구성한다

- **대상:** `ReportService.findExpensesByPeriod()`, `ReportService.findIncomeByPeriod()`
- **시나리오:** 월·연도 단위의 수입 및 지출 집계 조회 시 해당하는 분개 유형, 조회 기간 및 집계 단위를 Repository에 전달하고, 반환된 집계 결과를 순서와 금액의 변경 없이 응답으로 구성한다.
- **사전 조건:**
    - 아래 입력 조건에 해당하는 조회 기간과 집계 단위를 사용한다.
    - Repository는 각 집계 단위의 기간에 대응하는 Projection 3건을 순서대로 반환한다.
    - 지출 집계 금액은 각각 `30000.25`, `0`, `-5000.50`이다.
    - 수입 집계 금액은 각각 `100000.75`, `0`, `50000`이다.
- **실행:** `findExpensesByPeriod()`, `findIncomeByPeriod()` 호출
- **기대 결과:**
    - 지출 조회에는 `EXPENSE`가 전달된다.
    - 수입 조회에는 `REVENUE`가 전달된다.
    - 시작일, 종료일 및 집계 단위가 변경 없이 전달된다.
    - 각 조회는 Repository가 반환한 Projection에 대응하는 `PeriodReportResponse` 3건을 반환한다.
    - 각 응답의 `period`와 `amount`는 해당 Projection과 일치한다.
    - Repository가 반환한 기간 순서를 유지한다.
    - 집계 금액이 0원 또는 음수라는 이유로 결과가 제외되지 않는다.
    - 소수점 금액을 포함한 집계 금액이 변경되지 않는다.
- **테스트 형태:** `@ParameterizedTest`

#### 입력 조건

| 집계 단위 | 시작일 | 종료일 | 반환 기간 |
|---|---|---|---|
| `MONTH` | 2026-01-01 | 2026-03-31 | `2026-01`, `2026-02`, `2026-03` |
| `YEAR` | 2024-01-01 | 2026-12-31 | `2024`, `2025`, `2026` |

### 2. 시작일과 종료일이 동일하면 조회를 허용한다

- **대상:** `ReportService.findExpensesByPeriod()`
- **시나리오:** 조회 시작일과 종료일이 동일한 경우 유효한 날짜 범위로 처리하고 기간별 집계 결과를 반환한다.
- **사전 조건:**
    - `startDate = 2026-03-15`
    - `endDate = 2026-03-15`
    - `unit = MONTH`
    - Repository는 `period = "2026-03"`, `amount = 12345.67`인 Projection 1건을 반환하도록 구성한다.
- **실행:** `findExpensesByPeriod()` 호출
- **기대 결과:**
    - 예외가 발생하지 않는다.
    - Repository에 `EXPENSE`, 시작일, 종료일 및 `MONTH`가 변경 없이 전달된다.
    - 응답 1건이 반환된다.
    - 응답의 `period`는 `"2026-03"`, `amount`는 `12345.67`이다.
- **테스트 형태:** `@Test`

### 3. 시작일이 종료일보다 늦으면 예외를 발생시킨다

- **대상:** `ReportService.findExpensesByPeriod()`, `ReportService.findIncomeByPeriod()`
- **시나리오:** 조회 시작일이 종료일보다 늦으면 수입·지출 기간 단위 집계를 거부한다.
- **사전 조건:**
    - `startDate = 2026-08-31`
    - `endDate = 2026-08-01`
    - `unit = MONTH`
    - `ReportQueryRepository`는 Mock으로 구성한다.
- **실행:** 두 집계 메서드 호출
- **기대 결과:**
    - 두 메서드 모두 `GrimaultException`을 발생시킨다.
    - 예외 코드가 `INVALID_TRANSACTION_DATE_RANGE`와 일치한다.
    - Repository는 호출되지 않는다.
- **테스트 형태:** `@Test`