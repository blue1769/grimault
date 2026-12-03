# 거래 수정 시 손익 분류 검증 (Transaction Category Validation)

## 개요

기존 손익 소분류는 자신이나 상위 대분류가 비활성 상태라도 유지할 수 있다.
실제로 변경되는 소분류는 존재하며 선택 가능 상태이고 거래 유형에 적합해야 한다.

## 테스트 대상

- `TransactionService.update()`

## 테스트 시나리오

### 1. 기존 선택 불가능한 소분류의 참조를 유지할 수 있다

- **대상:** `TransactionService.update()`
- **시나리오:** 기존 소분류 또는 그 상위 대분류가 비활성 상태여도 기존 참조를 유지하는 수정은 허용한다.
- **사전 조건:**
    - 식별자와 유효한 분개 두 건이 설정된 기존 SPENDING 거래를 구성한다.
    - 기존 계정은 활성 BANK이며 기존 소분류의 유형은 EXPENSE다.
    - Repository는 Mock으로 구성하며 `findByIdForUpdate(id)`는 기존 거래를 반환한다.
    - Mapper와 Validator는 실제 구현을 사용한다.
- **실행:** `update(id, request)` 호출 (금액 변경을 공통으로 포함)
- **기대 결과:**
    - 수정이 성공하고 기존 소분류 참조를 유지한다.
    - 해당 소분류를 신규 참조로 재조회하지 않는다.
    - 변경 금액으로 양쪽 분개가 재구성되며 분개 합계는 0이다.
    - 응답의 분류 ID·표시명 및 금액이 수정 후 분개와 일치한다.
- **테스트 형태:** `@ParameterizedTest`

#### 입력 조건

| 후보 ID | 대분류 활성 여부 | 소분류 활성 여부 | 요청 categoryItemId |
|---|---|---|---|
| 19 | true | false | 생략 |
| 19 | true | false | 기존 ID 명시 |
| 20 | false | true | 생략 |
| 20 | false | true | 기존 ID 명시 |

### 2. 존재하지 않거나 선택 불가능한 소분류로 변경할 수 없다

- **대상:** `TransactionService.update()`
- **시나리오:** 기존 참조와 다른 소분류가 존재하지 않거나 선택 불가능하면 수정에 실패한다.
- **사전 조건:**
    - 유효한 기존 SPENDING 거래 및 분개 두 건을 구성한다.
    - 기존 금융 계정은 활성 BANK다.
    - 요청 소분류 ID는 기존 ID와 다르며 존재하는 경우 EXPENSE 유형이다.
    - Repository는 Mock으로 구성하며 기존 거래와 입력 조건의 소분류 조회 결과를 반환한다.
    - Mapper와 Validator는 실제 구현을 사용한다.
- **실행:** `update(id, request)` 호출
- **기대 결과:**
    - `INVALID_TRANSACTION_CATEGORY`에 해당하는 `GrimaultException`이 발생한다.
    - 기존 거래 헤더 및 분개 객체와 그 상태는 변경되지 않는다.
- **테스트 형태:** `@ParameterizedTest`

#### 입력 조건

| 후보 ID | 소분류 존재 여부 | 대분류 활성 여부 | 소분류 활성 여부 |
|---|---|---|---|
| 21 | false | - | - |
| 22 | true | true | false |
| 22 | true | false | true |

### 3. 거래 유형과 일치하지 않는 손익 분류로 변경할 수 없다

- **대상:** `TransactionService.update()`
- **시나리오:** 변경 대상 소분류의 유형이 기존 거래 유형과 일치하지 않으면 수정에 실패한다.
- **사전 조건:**
    - 유효한 기존 거래 및 분개 두 건을 구성한다.
    - 변경 소분류는 기존과 다른 ID를 가지며 상위 대분류와 자신의 활성 상태가 모두 참이다.
    - Repository는 Mock으로 구성하며 기존 거래와 변경 소분류를 반환한다.
    - Mapper와 Validator는 실제 구현을 사용한다.
- **실행:** `update(id, request)` 호출
- **기대 결과:**
    - `INVALID_TRANSACTION_CATEGORY`에 해당하는 `GrimaultException`이 발생한다.
    - 기존 거래 헤더 및 분개 객체와 그 상태는 변경되지 않는다.
- **테스트 형태:** `@ParameterizedTest`

#### 입력 조건

| 후보 ID | 거래 유형 | 변경 대상 분류 유형 |
|---|---|---|
| 23 | SPENDING | INCOME |
| 23 | INCOME_RECEIPT | EXPENSE |
| 23 | REFUND | INCOME |
