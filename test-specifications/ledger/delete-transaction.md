# 거래 삭제 (Delete Transaction)

## 개요

일반 거래 유형의 물리 삭제를 허용하며, 삭제 대상 거래에 대한 삭제 명령을 수행한다.

## 테스트 대상

- `TransactionService.delete()`

## 테스트 시나리오

### 1. 일반 거래를 삭제한다

- **대상:** `TransactionService.delete()`
- **시나리오:** 존재하는 일반 거래에 대한 삭제 요청을 정상적으로 수행한다.
- **사전 조건:**
    - 식별자가 설정된 일반 거래 엔티티를 구성한다.
    - Repository는 Mock으로 구성하며 `findByIdForUpdate(id)`는 해당 거래를 반환한다.
- **실행:** `delete(id)` 호출
- **기대 결과:**
    - 예외가 발생하지 않는다.
    - Repository의 `delete()`가 조회된 거래 객체를 대상으로 정확히 한 번 호출된다.
- **테스트 형태:** `@Test`

실제 DB의 거래 및 분개 물리 삭제는 검증하지 않는다.