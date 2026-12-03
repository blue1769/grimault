# 거래 수정 및 속성 변경 정책 (Transaction Update Policy)

## 개요

수정 요청에서 생략된 속성은 유지하며 선택 속성에 전달된 명시적 null은 값을 제거한다.
거래 유형별 필수 조건과 수정 가능한 속성의 범위를 유지하고,
일반 거래 수정 대상이 아닌 거래 또는 존재하지 않는 거래의 수정은 거부한다.

## 테스트 대상

- `TransactionService.update()`
- `UpdateTransactionRequest.hasOnlyAllowedFields()` (서비스 실행 경로에서 실제 구현 사용)

## 테스트 시나리오

### 1. 생략된 속성을 유지하고 전달된 선택 속성의 값을 변경한다

- **대상:** `TransactionService.update()`
- **시나리오:** 생략, 명시적 null, 실제 값 전달에 따라 기존 거래의 헤더를 수정한다.
- **사전 조건:**
    - 식별자와 생성 시각이 설정된 실제 거래에 유효한 분개 두 건을 구성한다.
    - 입력 조건에 해당하는 선택 속성의 기존 값을 설정하고 전체 헤더 및 기존 분개 상태를 실행 전에 보관한다.
    - Repository는 Mock으로 구성하며 `findByIdForUpdate(id)`는 기존 거래를 반환한다.
    - Mapper와 Validator는 실제 구현을 사용한다.
    - DTO는 직접 생성한다. 생략은 `JsonNullable.undefined()`, 제거는 `JsonNullable.of(null)`, 값 설정은 `JsonNullable.of(value)`로 구성한다.
- **실행:** `update(id, request)` 호출
- **기대 결과:**
    - 명시적 null이 전달된 선택 속성은 null로 변경된다.
    - 값이 전달된 속성은 요청값과 일치한다. Boolean false도 생략으로 해석하지 않는다.
    - 그 밖의 생략 속성은 기존 값을 유지한다.
    - 기존 거래 ID·유형·생성 시각 및 분개 두 객체와 그 상태는 유지된다.
    - 응답은 수정 후 거래 정보와 유형별 응답 계약에 일치한다.
- **테스트 형태:** `@ParameterizedTest`

#### 입력 조건

| 후보 ID | 거래 유형 | 기존 값 | 전달 속성 | 기대 결과 |
|---|---|---|---|---|
| 28 | SPENDING | merchant, paymentMethod, tags 설정; isWaste = true | description만 변경 | 나머지 모든 속성 유지 |
| 29 | SPENDING | paymentMethod, tags 설정; isWaste = true | paymentMethod = null, tags = null, isWaste = false | 선택 속성 제거, false 반영 |
| 29 | SPENDING | paymentMethod, tags = null | paymentMethod, tags 실제 값 | 요청값 설정 |
| 29 | INCOME_RECEIPT | merchant 설정 | merchant = null | 수입처 제거 |
| 29 | INCOME_RECEIPT | merchant = null | merchant 실제 값 | 수입처 설정 |
| 29 | REFUND | merchant, tags 설정 | merchant = null, tags = null | 선택 속성 제거 |
| 29 | REFUND | merchant, tags = null | merchant, tags 실제 값 | 선택 속성 설정 |
| 29 | TRANSFER | tags 설정 | tags = null | 태그 제거 |
| 29 | TRANSFER | tags = null | tags 실제 값 | 태그 설정 |

### 2. 소비 거래의 필수 거래처 제거를 거부한다

- **대상:** `TransactionService.update()`
- **시나리오:** SPENDING의 merchant에 명시적 null을 전달하면 수정에 실패한다.
- **사전 조건:**
    - merchant가 설정된 유효한 기존 SPENDING 거래와 분개 두 건을 구성한다.
    - Repository는 Mock으로 구성하며 기존 거래를 반환한다.
    - DTO의 merchant를 `JsonNullable.of(null)`로 구성한다.
- **실행:** `update(id, request)` 호출
- **기대 결과:**
    - `INVALID_TRANSACTION_UPDATE`에 해당하는 `GrimaultException`이 발생한다.
    - 기존 거래 헤더 및 분개 객체와 그 상태는 변경되지 않는다.
- **테스트 형태:** `@Test`

후보 ID: 30

### 3. 거래 유형에서 사용하지 않는 속성의 전달을 거부한다

- **대상:** `TransactionService.update()`
- **시나리오:** 기존 거래 유형의 수정 가능 범위에 포함되지 않는 속성이 전달되면 값 또는 명시적 null 여부와 관계없이 수정에 실패한다.
- **사전 조건:**
    - 입력 조건의 거래 유형에 적합한 유효한 기존 거래와 분개 두 건을 구성한다.
    - Repository는 Mock으로 구성하며 기존 거래를 반환한다.
    - 미사용 속성 하나를 `JsonNullable.of(value)` 또는 `JsonNullable.of(null)`로 구성한다.
    - 나머지 요청 속성은 모두 생략하며 `hasOnlyAllowedFields()`는 실제 구현을 사용한다.
- **실행:** `update(id, request)` 호출
- **기대 결과:**
    - `TRANSACTION_UPDATE_FIELD_NOT_ALLOWED`에 해당하는 `GrimaultException`이 발생한다.
    - 기존 거래 헤더 및 분개 객체와 그 상태는 변경되지 않는다.
- **테스트 형태:** `@ParameterizedTest`

#### 입력 조건

| 후보 ID | 거래 유형 | 미사용 속성 |
|---|---|---|
| 31 | SPENDING | sourceAccountId, targetAccountId |
| 31 | INCOME_RECEIPT | sourceAccountId, targetAccountId, paymentMethod, isWaste |
| 31 | TRANSFER | accountId, categoryItemId, merchant, paymentMethod, isWaste |
| 31 | REFUND | sourceAccountId, targetAccountId, paymentMethod, isWaste |

각 속성은 독립적으로 전달한다. 유효한 자료형의 값을 전달하는 경우와 명시적 null을 전달하는 경우를 검증한다.
이는 DTO 상태가 이미 구성되었다는 전제의 도메인 검증이며, Bean Validation에서 먼저 거부할 수 있는 요청의 HTTP 오류 우선순위를 검증하는 것이 아니다.

### 4. 기초 잔액 거래의 수정을 거부한다

- **대상:** `TransactionService.update()`
- **시나리오:** OPENING_BALANCE 거래는 일반 거래 수정 대상에서 제외한다.
- **사전 조건:**
    - 유효한 기존 OPENING_BALANCE 거래 및 분개 두 건을 구성한다.
    - Repository는 Mock으로 구성하며 기존 거래를 반환한다.
    - description을 변경하는 요청을 구성한다.
- **실행:** `update(id, request)` 호출
- **기대 결과:**
    - `OPENING_BALANCE_MODIFICATION_NOT_ALLOWED`에 해당하는 `GrimaultException`이 발생한다.
    - 기존 거래 헤더 및 분개 객체와 그 상태는 변경되지 않는다.
- **테스트 형태:** `@Test`

후보 ID: 32

### 5. 존재하지 않는 거래의 수정을 거부한다

- **대상:** `TransactionService.update()`
- **시나리오:** 수정 대상 거래가 존재하지 않으면 수정에 실패한다.
- **사전 조건:**
    - Repository는 Mock으로 구성하며 `findByIdForUpdate(id)`는 null을 반환한다.
    - 유효한 description 변경 요청을 구성한다.
- **실행:** `update(id, request)` 호출
- **기대 결과:**
    - `TRANSACTION_NOT_FOUND`에 해당하는 `GrimaultException`이 발생한다.
    - 금융 계정 및 손익 분류 참조 조회가 수행되지 않는다.
    - 신규 거래 저장이 호출되지 않는다.
- **테스트 형태:** `@Test`

후보 ID: 33

JSON 역직렬화, Bean Validation 연동, HTTP 응답 상태 및 오류 응답 직렬화는 검증하지 않는다.
