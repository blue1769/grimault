# 거래 목록 조회 조건 검증 (Invalid Transaction List)

## 개요

거래 목록 조회 시 조회 기간, 거래 유형 필터 및 Cursor의 유효성을 검증한다.

유효하지 않은 조회 조건이 전달되면 거래 조회를 진행하지 않고 해당 조건에 대응하는 비즈니스 예외를 발생시켜야 한다.

## 테스트 대상

- `TransactionService.findAll()`

## 테스트 시나리오

### 1. 시작일이 종료일보다 늦으면 조회할 수 없다

- **대상:** `TransactionService.findAll()`
- **시나리오:** 조회 기간의 시작일이 종료일보다 늦으면 요청을 거부한다.
- **사전 조건:**
    - `startDate = 2026-01-31`
    - `endDate = 2026-01-01`
    - 나머지 조회 조건은 유효함
- **실행:** `findAll()` 호출
- **기대 결과:**
    - `GrimaultException` 발생
    - 예외의 `errorCode`가 `ErrorCode.INVALID_TRANSACTION_DATE_RANGE`와 일치
    - `TransactionQueryRepository.findAll()`은 호출되지 않음
- **테스트 형태:** `@Test`

### 2. 유효하지 않은 거래 유형이 포함되면 조회할 수 없다

- **대상:** `TransactionService.findAll()`
- **시나리오:** 지원하지 않는 거래 유형 또는 빈 문자열이 거래 유형 필터에 포함되면 요청 전체를 거부한다.
- **사전 조건:**
    - 유효한 조회 기간 및 페이지 조건
    - 거래 유형 필터가 아래 입력 조건에 해당함
- **실행:** `findAll()` 호출
- **기대 결과:**
    - `GrimaultException` 발생
    - 예외의 `errorCode`가 `ErrorCode.INVALID_TRANSACTION_TYPE`과 일치
    - `TransactionQueryRepository.findAll()`은 호출되지 않음
- **테스트 형태:** `@ParameterizedTest`

#### 입력 조건

| types |
|---|
| `listOf("UNKNOWN")` |
| `listOf("SPENDING", "UNKNOWN")` |
| `listOf("")` |
| `listOf(" ")` |
| `listOf("SPENDING", "")` |

### 3. 명시적으로 전달된 거래 유형 목록이 비어 있으면 조회할 수 없다

- **대상:** `TransactionService.findAll()`
- **시나리오:** 거래 유형 필터의 생략과 달리 명시적으로 전달된 빈 목록은 유효하지 않은 조회 조건으로 처리한다.
- **사전 조건:**
    - 유효한 조회 기간 및 페이지 조건
    - `types = emptyList()`
- **실행:** `findAll()` 호출
- **기대 결과:**
    - `GrimaultException` 발생
    - 예외의 `errorCode`가 `ErrorCode.INVALID_TRANSACTION_TYPE`과 일치
    - `TransactionQueryRepository.findAll()`은 호출되지 않음
- **테스트 형태:** `@Test`

### 4. Cursor의 거래 ID가 양수가 아니면 조회할 수 없다

- **대상:** `TransactionService.findAll()`
- **시나리오:** Cursor의 거래 ID가 0 이하이면 요청을 거부한다.
- **사전 조건:**
    - `startDate = 2026-01-01`
    - `endDate = 2026-01-31`
    - Cursor의 거래일은 `2026-01-15`
    - Cursor의 거래 ID는 아래 입력 조건에 해당함
- **실행:** `findAll()` 호출
- **기대 결과:**
    - `GrimaultException` 발생
    - 예외의 `errorCode`가 `ErrorCode.INVALID_TRANSACTION_CURSOR`와 일치
    - `TransactionQueryRepository.findAll()`은 호출되지 않음
- **테스트 형태:** `@ParameterizedTest`

#### 입력 조건

| Cursor ID |
|---:|
| 0 |
| -1 |

### 5. Cursor의 거래일이 조회 기간을 벗어나면 조회할 수 없다

- **대상:** `TransactionService.findAll()`
- **시나리오:** Cursor의 거래일이 조회 기간에 포함되지 않으면 요청을 거부한다.
- **사전 조건:**
    - `startDate = 2026-01-01`
    - `endDate = 2026-01-31`
    - Cursor의 거래 ID는 양수
    - Cursor의 거래일은 아래 입력 조건에 해당함
- **실행:** `findAll()` 호출
- **기대 결과:**
    - `GrimaultException` 발생
    - 예외의 `errorCode`가 `ErrorCode.INVALID_TRANSACTION_CURSOR`와 일치
    - `TransactionQueryRepository.findAll()`은 호출되지 않음
- **테스트 형태:** `@ParameterizedTest`

#### 입력 조건

| Cursor 거래일 |
|---|
| 2025-12-31 |
| 2026-02-01 |