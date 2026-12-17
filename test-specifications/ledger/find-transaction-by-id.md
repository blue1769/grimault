# 거래 단건 조회 (Find Transaction By ID)

## 개요

거래 ID로 단일 금융 거래를 조회하고 기존 `TransactionMapper`를 통해 `TransactionResponse`를 반환한다.

존재하지 않는 거래에 대해서는 `TRANSACTION_NOT_FOUND` 예외를 발생시킨다.

## 테스트 대상

- `TransactionService.findById()`

## 테스트 시나리오

### 1. 존재하는 거래를 조회하고 응답을 반환한다

- **대상:** `TransactionService.findById()`
- **시나리오:** 존재하는 거래 ID를 전달하면 해당 거래를 조회하여 `TransactionResponse`로 반환한다.
- **사전 조건:**
    - 조회 대상 거래 및 분개가 존재한다.
    - `TransactionRepository`는 Mock으로 구성한다.
    - `findById()`가 해당 거래를 반환하도록 구성한다.
    - `TransactionMapper`는 실제 구현을 사용한다.
- **실행:** `findById(id)` 호출
- **기대 결과:**
    - `TransactionRepository.findById()`가 요청 ID로 한 번 호출된다.
    - 응답 ID가 요청 ID와 일치한다.
    - 반환된 `TransactionResponse`의 속성이 조회된 거래 및 기존 응답 계약과 일치한다.
- **테스트 형태:** `@Test`

### 2. 존재하지 않는 거래 조회 시 예외를 발생시킨다

- **대상:** `TransactionService.findById()`
- **시나리오:** 존재하지 않는 거래 ID를 전달하면 `TRANSACTION_NOT_FOUND` 예외가 발생한다.
- **사전 조건:**
    - `TransactionRepository`는 Mock으로 구성한다.
    - `findById()`가 `Optional.empty()`를 반환하도록 구성한다.
- **실행:** `findById(id)` 호출
- **기대 결과:**
    - `TransactionRepository.findById()`가 요청 ID로 한 번 호출된다.
    - `GrimaultException`이 발생한다.
    - 예외 코드가 `TRANSACTION_NOT_FOUND`와 일치한다.
- **테스트 형태:** `@Test`