# 거래 삭제 제한 (Invalid Transaction Deletion)

## 개요

기초 잔액 거래 또는 존재하지 않는 거래에 대한 삭제 요청을 거부한다.

## 테스트 대상

- `TransactionService.delete()`

## 테스트 시나리오

### 1. 기초 잔액 거래의 삭제를 거부한다

- **대상:** `TransactionService.delete()`
- **시나리오:** OPENING_BALANCE 거래는 일반 거래 삭제 대상에서 제외한다.
- **사전 조건:**
    - 식별자가 설정된 OPENING_BALANCE 거래 엔티티를 구성한다.
    - Repository는 Mock으로 구성하며 `findByIdForUpdate(id)`는 해당 거래를 반환한다.
- **실행:** `delete(id)` 호출
- **기대 결과:**
    - `OPENING_BALANCE_DELETION_NOT_ALLOWED`에 해당하는 `GrimaultException`이 발생한다.
    - Repository의 `delete()`는 호출되지 않는다.
- **테스트 형태:** `@Test`

### 2. 존재하지 않는 거래의 삭제를 거부한다

- **대상:** `TransactionService.delete()`
- **시나리오:** 삭제 대상 거래가 존재하지 않으면 삭제에 실패한다.
- **사전 조건:**
    - Repository는 Mock으로 구성하며 `findByIdForUpdate(id)`는 null을 반환한다.
- **실행:** `delete(id)` 호출
- **기대 결과:**
    - `TRANSACTION_NOT_FOUND`에 해당하는 `GrimaultException`이 발생한다.
    - Repository의 `delete()`는 호출되지 않는다.
- **테스트 형태:** `@Test`