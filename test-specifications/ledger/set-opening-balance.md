# 기초 잔액 설정 (Set Opening Balance)

## 개요

금융 계정의 기초 잔액은 `OPENING_BALANCE` 거래 및 분개로 관리한다.

기존 거래의 존재 여부와 요청 금액에 따라 신규 생성, 유지, 재분개 또는 삭제를 수행한다. 기초 잔액이 0원이면 거래가 존재하지 않는다.

## 테스트 대상

- `OpeningBalanceService.set()`

## 테스트 시나리오

### 1. 양수 금액으로 신규 기초 잔액 거래를 생성한다

- **대상:** `OpeningBalanceService.set()`
- **시나리오:** 기존 기초 잔액 거래가 없는 금융 계정에 양수 금액을 설정하면 계정 유형에 맞는 분개를 생성한다.
- **사전 조건:**
    - 금융 계정 ID는 `1`, 원장 시작일은 `2026-12-01`이다.
    - 계정 유형과 세부 분류는 다음 입력 조합을 사용한다.
        - `ASSET / BANK`
        - `LIABILITY / LOAN`
    - `TransactionRepository.findOpeningBalance(1)`은 `null`을 반환한다.
    - `AccountRepository.findCapitalAccount()`는 ID가 `10`인 `EQUITY / CAPITAL` 계정을 반환한다.
- **실행:** `set(account, BigDecimal("123456.78"))` 호출
- **기대 결과:**
    - 반환 금액은 `123456.78`이다.
    - `TransactionRepository.save()`에 신규 거래가 한 번 전달된다.
    - 거래 유형은 `OPENING_BALANCE`, 거래일은 `2026-12-01`, 적요는 `기초 잔액`이다.
    - 분개는 정확히 두 건이며 각각 대상 금융 계정과 CAPITAL 계정을 참조한다.
    - 자산 계정은 `+123456.78`, CAPITAL 계정은 `-123456.78`이다.
    - 부채 계정은 `-123456.78`, CAPITAL 계정은 `+123456.78`이다.
    - 각 분개의 유형은 참조 계정의 유형과 일치하며, 분개 합계는 0이다.
- **테스트 형태:** `@ParameterizedTest`

### 2. 동일한 금액을 설정하면 기존 거래와 분개를 유지한다

- **대상:** `OpeningBalanceService.set()`
- **시나리오:** 기존 기초 잔액과 요청 금액이 수치상 동일하면 거래와 분개를 변경하지 않는다.
- **사전 조건:**
    - ID가 `1`인 자산 계정의 기존 기초 잔액 거래가 존재한다.
    - 기존 분개는 대상 계정 `+100.00`, CAPITAL 계정 `-100.00`이다.
    - `TransactionRepository.findOpeningBalance(1)`은 기존 거래를 반환한다.
- **실행:** `set(account, BigDecimal("100"))` 호출
- **기대 결과:**
    - 반환 금액은 수치상 `100`이다.
    - 기존 거래와 두 분개 객체 및 금액은 그대로 유지된다.
    - CAPITAL 계정 조회 및 거래 저장·삭제 호출이 발생하지 않는다.
- **테스트 형태:** `@Test`

### 3. 다른 양수 금액을 설정하면 기존 거래를 유지하고 분개를 교체한다

- **대상:** `OpeningBalanceService.set()`
- **시나리오:** 기존 기초 잔액과 다른 양수 금액을 설정하면 거래의 식별자와 헤더를 유지하고 새로운 금액으로 재분개한다.
- **사전 조건:**
    - ID가 `1`인 금융 계정과 ID가 `10`인 CAPITAL 계정이 존재한다.
    - 계정 유형과 세부 분류는 `ASSET / BANK`, `LIABILITY / LOAN`의 두 조합을 사용한다.
    - ID가 `100`인 기존 `OPENING_BALANCE` 거래가 있으며, 기존 기초 잔액은 `100.00`이다.
    - 기존 분개 두 건은 해당 계정 유형에 맞는 부호로 구성한다.
    - 기존 거래의 식별자, 헤더 속성 및 분개 객체를 실행 전에 확보한다.
    - `TransactionRepository.findOpeningBalance(1)`은 기존 거래를 반환한다.
    - `AccountRepository.findCapitalAccount()`는 준비된 CAPITAL 계정을 반환한다.
- **실행:** `set(account, BigDecimal("234567.89"))` 호출
- **기대 결과:**
    - 반환 금액은 `234567.89`이다.
    - 기존 거래의 ID와 헤더 속성은 변경되지 않는다.
    - 기존 분개 객체는 제거되고 새로운 분개 두 건으로 교체된다.
    - 자산 계정은 `+234567.89`, CAPITAL 계정은 `-234567.89`이다.
    - 부채 계정은 `-234567.89`, CAPITAL 계정은 `+234567.89`이다.
    - 각 분개의 유형은 참조 계정의 유형과 일치하며, 분개 합계는 0이다.
    - 새로운 거래 저장 및 기존 거래 삭제 호출은 발생하지 않는다.
- **테스트 형태:** `@ParameterizedTest`

### 4. 기존 기초 잔액을 0원으로 설정하면 거래를 삭제한다

- **대상:** `OpeningBalanceService.set()`
- **시나리오:** 기존 기초 잔액 거래가 있는 계정에 0원을 설정하면 해당 거래를 삭제한다.
- **사전 조건:**
    - ID가 `1`인 자산 계정의 기존 기초 잔액 거래가 존재한다.
    - 기존 분개는 대상 계정 `+100.00`, CAPITAL 계정 `-100.00`이다.
    - `TransactionRepository.findOpeningBalance(1)`은 기존 거래를 반환한다.
- **실행:** `set(account, BigDecimal.ZERO)` 호출
- **기대 결과:**
    - 반환 금액은 `0`이다.
    - `TransactionRepository.delete()`에 기존 거래가 한 번 전달된다.
    - CAPITAL 계정 조회 및 신규 거래 저장 호출은 발생하지 않는다.
- **테스트 형태:** `@Test`

### 5. 기존 기초 잔액 거래가 없으면 0원 설정 시 거래를 생성하지 않는다

- **대상:** `OpeningBalanceService.set()`
- **시나리오:** 기존 기초 잔액 거래가 없는 계정에 0원을 설정하면 거래를 생성하거나 삭제하지 않는다.
- **사전 조건:**
    - ID가 `1`인 자산 계정이 존재한다.
    - `TransactionRepository.findOpeningBalance(1)`은 `null`을 반환한다.
- **실행:** `set(account, BigDecimal.ZERO)` 호출
- **기대 결과:**
    - 반환 금액은 `0`이다.
    - CAPITAL 계정 조회 및 거래 저장·삭제 호출이 발생하지 않는다.
- **테스트 형태:** `@Test`
