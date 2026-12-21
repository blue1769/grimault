# 분류별 수입·지출 집계 (Find Category Reports)

## 개요

지출 및 수입 분류별 집계 조회 시 Repository가 반환한 집계 결과를 대·소분류 계층으로 구성하고, 각 대분류의 금액을 소분류 금액의 합계로 산출한다.

순집계 금액이 0원 또는 음수인 분류도 유지하며, 대분류 필터와 조회 기간을 전달하고 유효하지 않은 날짜 범위를 거부한다.

## 테스트 대상

- `ReportService.findExpensesByCategory()`
- `ReportService.findIncomeByCategory()`

## 테스트 시나리오

### 1. 지출 집계 결과를 대·소분류 계층으로 구성한다

- **대상:** `ReportService.findExpensesByCategory()`
- **시나리오:** 복수의 대분류와 소분류에 대한 집계 결과를 계층별 응답으로 구성하고 금액을 합산한다.
- **사전 조건:**
    - 유효한 조회 기간을 전달한다.
    - `ReportQueryRepository`가 다음 순서로 Projection을 반환한다.
        - 식비(ID 1) / 외식(ID 10): 30000
        - 식비(ID 1) / 카페(ID 11): 10000
        - 교통(ID 2) / 대중교통(ID 20): 5000
- **실행:** `findExpensesByCategory()` 호출
- **기대 결과:**
    - 대분류 2개가 반환된다.
    - 식비의 소분류는 외식, 카페 순서로 반환되고 금액은 각각 30000, 10000이다.
    - 식비의 대분류 금액은 40000이다.
    - 교통의 소분류는 대중교통 1개이고 대분류 금액은 5000이다.
    - 대·소분류의 ID와 명칭이 Projection과 일치한다.
    - Repository가 반환한 대·소분류 순서를 유지한다.
- **테스트 형태:** `@Test`

### 2. 수입과 지출에 해당하는 분개 유형으로 조회한다

- **대상:** `ReportService.findExpensesByCategory()`, `ReportService.findIncomeByCategory()`
- **시나리오:** 수입과 지출 조회 시 각각 해당하는 분개 유형을 Repository에 전달한다.
- **사전 조건:**
    - 유효한 동일 조회 기간을 사용한다.
    - 두 조회의 `categoryId`는 `null`이다.
    - Repository는 각 조회에 대응하는 Projection을 반환하도록 구성한다.
- **실행:** 두 집계 메서드 호출
- **기대 결과:**
    - 지출 조회에는 `EXPENSE`가 전달된다.
    - 수입 조회에는 `REVENUE`가 전달된다.
    - 조회 기간과 `categoryId`가 변경 없이 전달된다.
    - 각 조회는 해당 Projection에 대응하는 응답을 반환한다.
- **테스트 형태:** `@Test`

### 3. 순집계 금액이 0원 또는 음수여도 분류를 유지한다

- **대상:** `ReportService.findExpensesByCategory()`
- **시나리오:** 집계 대상 분개가 존재하면 순집계 금액과 관계없이 해당 대·소분류를 반환한다.
- **사전 조건:**
    - 유효한 조회 기간을 전달한다.
    - Repository는 동일한 대분류 및 소분류에 대해 아래 입력 조건의 금액을 가진 Projection 1건을 반환한다.
- **실행:** `findExpensesByCategory()` 호출
- **기대 결과:**
    - 대분류 1개와 소분류 1개가 반환된다.
    - 대분류와 소분류의 `amount`가 입력된 금액과 일치한다.
    - 금액이 0원 또는 음수라는 이유로 분류가 제외되지 않는다.
- **테스트 형태:** `@ParameterizedTest`

#### 입력 조건

| 소분류 집계 금액 | 대분류 금액 | 소분류 금액 |
|---:|---:|---:|
| 0 | 0 | 0 |
| -5000 | -5000 | -5000 |

### 4. 대분류 필터를 전달하고 조회 결과가 없으면 빈 목록을 반환한다

- **대상:** `ReportService.findExpensesByCategory()`
- **시나리오:** 요청한 대분류 필터를 조회 조건에 반영하고, 일치하는 집계 결과가 없으면 빈 목록을 반환한다.
- **사전 조건:**
    - 유효한 조회 기간을 사용한다.
    - `categoryId = 10`을 전달한다.
    - Repository가 빈 목록을 반환하도록 구성한다.
- **실행:** `findExpensesByCategory()` 호출
- **기대 결과:**
    - Repository에 `categoryId = 10`이 전달된다.
    - 시작일과 종료일이 변경 없이 전달된다.
    - 빈 목록이 반환된다.
    - 예외가 발생하지 않는다.
- **테스트 형태:** `@Test`

### 5. 시작일이 종료일보다 늦으면 예외를 발생시킨다

- **대상:** `ReportService.findExpensesByCategory()`, `ReportService.findIncomeByCategory()`
- **시나리오:** 조회 시작일이 종료일보다 늦으면 수입·지출 집계를 거부한다.
- **사전 조건:**
    - `startDate = 2026-08-31`
    - `endDate = 2026-08-01`
    - `ReportQueryRepository`는 Mock으로 구성한다.
- **실행:** 두 집계 메서드 호출
- **기대 결과:**
    - 두 메서드 모두 `GrimaultException`을 발생시킨다.
    - 예외 코드가 `INVALID_TRANSACTION_DATE_RANGE`와 일치한다.
    - Repository는 호출되지 않는다.
- **테스트 형태:** `@Test`