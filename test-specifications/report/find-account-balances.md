# 계정별 누적 잔액 조회 (Find Account Balances)

## 개요

계정별 누적 잔액 조회 시 요청한 기준일을 Repository에 전달하고, 반환된 계정별 집계 결과를 응답 모델로 변환한다.

기준일에 별도의 과거·미래 날짜 제한을 적용하지 않으며, Repository가 반환한 계정 순서와 잔액의 부호 및 정밀도를 유지한다. 조회 대상 계정이 없으면 빈 목록을 반환한다.

## 테스트 대상

- `ReportService.findAccountBalances()`

## 테스트 시나리오

### 1. 기준일을 변경 없이 전달하고 계정별 누적 잔액 응답을 구성한다

- **대상:** `ReportService.findAccountBalances()`
- **시나리오:** 과거 또는 미래 기준일을 사용한 계정별 누적 잔액 조회 시 해당 기준일을 Repository에 전달하고, 반환된 집계 결과를 순서와 금액의 변경 없이 응답으로 구성한다.
- **사전 조건:**
    - 아래 입력 조건에 해당하는 기준일을 사용한다.
    - Repository는 다음 순서로 Projection 5건을 반환한다.

    | 계정 ID | 계정명 | 계정 유형 | 누적 잔액 |
    |---:|---|---|---:|
    | 3 | 신한은행 | `ASSET` | 1500000.25 |
    | 7 | 신한카드 | `LIABILITY` | -350000.50 |
    | 1 | 현금 | `ASSET` | -5000.75 |
    | 5 | 현대카드 | `LIABILITY` | 10000.50 |
    | 2 | 국민은행 | `ASSET` | 0 |

- **실행:** `findAccountBalances()` 호출
- **기대 결과:**
    - 과거·미래 기준일에 대해 예외가 발생하지 않는다.
    - Repository에 `asOfDate`가 변경 없이 전달된다.
    - Repository가 반환한 Projection에 대응하는 `AccountBalanceResponse` 5건을 반환한다.
    - 각 응답의 `accountId`, `accountName`, `type`, `balance`는 해당 Projection과 일치한다.
    - Repository가 반환한 계정 순서를 유지한다.
    - 계정 유형에 관계없이 잔액의 부호를 유지한다.
    - 잔액이 0원이라는 이유로 계정이 제외되지 않는다.
    - 소수점 금액을 포함한 누적 잔액이 변경되지 않는다.
- **테스트 형태:** `@ParameterizedTest`

#### 입력 조건

| 기준일 | 기대 결과 |
|---|---|
| 2000-01-01 | 기준일을 그대로 전달하고 계정별 잔액 응답 5건 반환 |
| 2099-12-31 | 기준일을 그대로 전달하고 계정별 잔액 응답 5건 반환 |

### 2. 조회 대상 계정이 없으면 빈 목록을 반환한다

- **대상:** `ReportService.findAccountBalances()`
- **시나리오:** 요청한 기준일에 조회 대상 계정이 없으면 빈 목록을 반환한다.
- **사전 조건:**
    - `asOfDate = 2000-01-01`
    - Repository는 빈 목록을 반환하도록 구성한다.
- **실행:** `findAccountBalances()` 호출
- **기대 결과:**
    - Repository에 `asOfDate`가 변경 없이 전달된다.
    - 빈 목록이 반환된다.
    - 예외가 발생하지 않는다.
- **테스트 형태:** `@Test`