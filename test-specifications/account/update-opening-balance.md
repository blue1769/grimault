# 계정 수정 시 기초 잔액 처리 (Update Account Opening Balance)

## 개요

금융 계정 수정 시 기초 잔액을 생략하거나 `null`로 전달하면 기존 금액을 유지한다.

비활성 계정과 `EQUITY` 계정에 대해서는 기초 잔액 변경을 허용하지 않는다.

## 테스트 대상

- `AccountService.update()`

## 테스트 시나리오

### 1. 기초 잔액을 수정하지 않으면 기존 금액을 반환한다

- **대상:** `AccountService.update()`
- **시나리오:** 계정명만 수정하고 기초 잔액을 생략하거나 `null`로 전달하면 기초 잔액을 변경하지 않고 기존 금액을 반환한다.
- **사전 조건:**
    - ID가 `1`인 활성 `ASSET / BANK` 계정이 존재한다.
    - `AccountRepository.findByIdForUpdate(1)`은 준비된 계정을 반환한다.
    - `OpeningBalanceService.find(1)`은 `123456.78`을 반환한다.
    - `UpdateAccountRequest.name = "수정 계정"`이며 `openingBalance`는 기본값 또는 명시적 `null`이다.
    - 나머지 수정 속성은 모두 `null`이다.
- **실행:** `update(1, body)` 호출
- **기대 결과:**
    - 계정명이 `수정 계정`으로 변경된다.
    - `OpeningBalanceService.set()` 호출은 발생하지 않는다.
    - 반환된 `AccountResponse.openingBalance`는 `123456.78`이다.
- **테스트 형태:** `@Test`
- 생략과 명시적 `null`은 Service에 전달되는 DTO 상태가 동일하므로 하나의 단위 테스트로 검증한다.

### 2. 비활성 계정의 기초 잔액 변경을 거부한다

- **대상:** `AccountService.update()`
- **시나리오:** 비활성 금융 계정에 기초 잔액 변경을 요청하면 예외를 발생시킨다.
- **사전 조건:**
    - ID가 `1`인 비활성 `ASSET / BANK` 계정이 존재한다.
    - `AccountRepository.findByIdForUpdate(1)`은 준비된 계정을 반환한다.
    - 요청 금액은 `0`, `123456.78`의 두 입력을 사용한다.
    - 나머지 수정 속성은 모두 `null`이다.
- **실행:** `update(1, body)` 호출
- **기대 결과:**
    - `GrimaultException`이 발생하며 오류 코드는 `INACTIVE_ACCOUNT_UPDATE`이다.
    - `OpeningBalanceService.set()` 호출은 발생하지 않는다.
- **테스트 형태:** `@ParameterizedTest`

### 3. EQUITY 계정의 기초 잔액 변경을 거부한다

- **대상:** `AccountService.update()`
- **시나리오:** EQUITY 계정에 기초 잔액 변경을 요청하면 예외를 발생시킨다.
- **사전 조건:**
    - ID가 `10`인 활성 `EQUITY / CAPITAL` 계정이 존재한다.
    - `AccountRepository.findByIdForUpdate(10)`은 준비된 계정을 반환한다.
    - 요청 금액은 `0`, `123456.78`의 두 입력을 사용한다.
    - 나머지 수정 속성은 모두 `null`이다.
- **실행:** `update(10, body)` 호출
- **기대 결과:**
    - `GrimaultException`이 발생하며 오류 코드는 `INVALID_ACCOUNT_UPDATE`이다.
    - `OpeningBalanceService.set()` 호출은 발생하지 않는다.
- **테스트 형태:** `@ParameterizedTest`
