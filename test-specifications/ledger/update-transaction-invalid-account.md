# 거래 수정 시 금융 계정 검증 (Transaction Account Validation)

## 개요

기존 금융 계정 참조는 현재 비활성 상태라도 유지할 수 있다.
실제로 변경되는 계정은 존재 및 활성 상태와 거래 유형별 사용 조건을 충족해야 하며,
이체의 계정 조합이 변경되면 두 계정의 조합 및 상이 여부를 검증한다.

## 테스트 대상

- `TransactionService.update()`

## 테스트 시나리오

### 1. 기존 비활성 금융 계정의 참조를 유지할 수 있다

- **대상:** `TransactionService.update()`
- **시나리오:** 기존 비활성 계정의 ID를 생략하거나 동일 ID를 명시 전달해도 거래 수정에 성공한다.
- **사전 조건:**
    - 기존 거래의 금융 계정은 거래 유형에 적합하지만 현재 비활성 상태다.
    - 기존 거래에 식별자 및 유효한 분개 두 건을 구성한다.
    - 참조 소분류 및 이체 상대 계정은 유효하며 거래일은 참여 계정의 시작일 이상이다.
    - Repository는 Mock으로 구성하며 `findByIdForUpdate(id)`는 기존 거래를 반환한다.
    - Mapper와 Validator는 실제 구현을 사용한다.
- **실행:** `update(id, request)` 호출 (금액 변경을 공통으로 포함)
- **기대 결과:**
    - 수정이 성공하고 기존 비활성 계정 참조가 유지된다.
    - 해당 계정을 신규 참조로 재조회하지 않는다.
    - 변경 금액으로 양쪽 분개가 재구성되고 분개 합계는 0이다.
    - 응답의 계정 참조 및 금액은 수정 후 분개와 일치한다.
- **테스트 형태:** `@ParameterizedTest`

#### 입력 조건

| 후보 ID | 거래 유형 | 비활성 계정 | 요청 계정 ID |
|---|---|---|---|
| 13 | SPENDING | CREDIT_CARD | 생략 |
| 14 | SPENDING | CREDIT_CARD | 기존 ID 명시 |
| 13 | TRANSFER | 원계정 BANK | 생략 |
| 14 | TRANSFER | 원계정 BANK | 기존 원계정 ID 명시 |

### 2. 존재하지 않거나 비활성 상태인 금융 계정으로 변경할 수 없다

- **대상:** `TransactionService.update()`
- **시나리오:** 기존 계정과 다른 ID를 전달한 경우 존재하지 않거나 비활성인 금융 계정을 참조하면 수정에 실패한다.
- **사전 조건:**
    - 유효한 기존 SPENDING 거래에 ID와 분개 두 건을 구성한다.
    - 변경 요청은 기존 계정과 다른 ID를 전달한다.
    - Repository는 Mock으로 구성하며 기존 거래 및 입력 조건의 계정 조회 결과를 반환한다.
    - Mapper와 Validator는 실제 구현을 사용한다.
- **실행:** `update(id, request)` 호출
- **기대 결과:**
    - `INVALID_TRANSACTION_ACCOUNT`에 해당하는 `GrimaultException`이 발생한다.
    - 기존 거래 헤더 및 분개 객체와 그 상태는 변경되지 않는다.
- **테스트 형태:** `@ParameterizedTest`

#### 입력 조건

| 후보 ID | 변경 대상 계정 | 기대 결과 |
|---|---|---|
| 15 | 존재하지 않는 계정 | 수정 거부 |
| 16 | 비활성 BANK 계정 | 수정 거부 |

### 3. 거래 유형에서 허용하지 않는 금융 계정 subtype으로 변경할 수 없다

- **대상:** `TransactionService.update()`
- **시나리오:** 변경된 계정의 subtype이 기존 거래 유형에서 허용되지 않으면 수정에 실패한다.
- **사전 조건:**
    - 유효한 기존 거래와 분개 두 건을 구성한다.
    - 변경 대상 계정은 기존과 다른 ID를 가진 활성 계정이며 거래일은 계정 시작일 이상이다.
    - 기존 손익 분류는 거래 유형에 적합하다.
    - Repository는 Mock으로 구성하며 기존 거래와 변경 계정을 반환한다.
    - Mapper와 Validator는 실제 구현을 사용한다.
- **실행:** `update(id, request)` 호출
- **기대 결과:**
    - `INVALID_TRANSACTION_ACCOUNT`에 해당하는 `GrimaultException`이 발생한다.
    - 기존 거래 헤더 및 분개 객체와 그 상태는 변경되지 않는다.
- **테스트 형태:** `@ParameterizedTest`

#### 입력 조건

| 후보 ID | 거래 유형 | 변경 대상 subtype |
|---|---|---|
| 17 | SPENDING | LOAN |
| 17 | INCOME_RECEIPT | CREDIT_CARD |
| 17 | REFUND | LOAN |

기존 등록 테스트에서 검증한 모든 subtype 조합을 반복하기보다 수정 시 검증 적용 여부를 확인한다.

### 4. 이체 계정 변경 후 동일 계정 또는 허용되지 않는 조합이면 수정에 실패한다

- **대상:** `TransactionService.update()`
- **시나리오:** 이체의 원계정 또는 목적계정을 변경한 결과 동일 계정 간 이체가 되거나 허용되지 않는 계정 조합이 되면 수정에 실패한다.
- **사전 조건:**
    - 기존 거래는 서로 다른 두 활성 계정으로 구성된 유효한 TRANSFER 거래다.
    - 변경 대상 계정은 존재하며 활성 상태이고 거래일은 참여 계정 시작일 이상이다.
    - Repository는 Mock으로 구성하며 기존 거래와 변경 계정을 반환한다.
    - Mapper와 Validator는 실제 구현을 사용한다.
- **실행:** `update(id, request)` 호출
- **기대 결과:**
    - `INVALID_TRANSACTION_ACCOUNT`에 해당하는 `GrimaultException`이 발생한다.
    - 기존 거래 헤더 및 분개 객체와 그 상태는 변경되지 않는다.
- **테스트 형태:** `@ParameterizedTest`

#### 입력 조건

| 후보 ID | 기존 조합 | 변경 요청 | 기대 결과 |
|---|---|---|---|
| 18 | BANK A → BANK B | targetAccountId = A | 동일 계정 간 이체 거부 |
| 18 | BANK A → BANK B | sourceAccountId = B | 동일 계정 간 이체 거부 |
| 18 | BANK → CREDIT_CARD | sourceAccountId = LOAN | LIABILITY → LIABILITY 거부 |
