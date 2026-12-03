# 거래 수정 및 분개 정합성 (Update Transaction)

## 개요

기존 거래의 유형을 유지하면서 금액과 참조 금융 계정 및 손익 분류를 수정한다.
수정 후 구성된 분개는 거래 단위 0-Sum invariant를 충족해야 하며,
수정 결과는 비즈니스 중심의 응답 모델로 변환되어야 한다.

## 테스트 대상

- `TransactionService.update()`
- `TransactionMapper.toUpdateEntity()`
- `TransactionMapper.toResponse()`

## 테스트 시나리오

### 1. 거래 유형과 변경된 참조에 따라 올바른 분개를 구성하고 응답을 반환한다

- **대상:** `TransactionService.update()`
- **시나리오:** 유효한 수정 요청에 대해 기존 거래의 식별 정보를 유지하면서
  수정 후 거래 유형별 회계 규칙을 충족하는 분개를 구성한다.
- **사전 조건:**
    - 식별자와 생성 시각이 설정된 실제 거래 엔티티에 유효한 기존 분개 두 건을 구성한다.
    - 기존 및 변경 참조 금융 계정과 손익 분류는 해당 거래 유형에서 사용할 수 있다.
    - 신규 참조는 존재하며 활성 또는 선택 가능 상태다.
    - 거래일은 모든 참여 금융 계정의 원장 시작일 이상이다.
    - Repository는 Mock으로 구성하며 `findByIdForUpdate(id)`는 기존 거래를 반환한다.
    - `TransactionMapper`와 `TransactionValidator`는 실제 구현을 사용한다.
    - 수정 요청은 `UpdateTransactionRequest`를 직접 생성하며, 전달하는 속성은 `JsonNullable.of(value)`, 생략하는 속성은 기본 `undefined()` 상태로 구성한다.
- **실행:** `update(id, request)` 호출
- **기대 결과:**
    - 기존 거래의 ID, 유형 및 생성 시각을 유지한다.
    - 거래 헤더에 요청한 변경 사항이 반영되고 생략한 속성은 유지된다.
    - 기존 분개 두 객체가 모두 교체되며 수정 후 정확히 두 개의 분개가 구성된다.
    - 각 분개는 기존 거래 객체를 참조한다.
    - 분개 유형, 참조 대상 및 금액의 부호가 입력 조건별 기대 결과와 일치한다.
    - 금융 계정 분개는 금융 계정만, 손익 분개는 손익 소분류만 참조한다.
    - 각 분개 금액의 절댓값은 수정 후 금액과 수치적으로 일치하며 두 금액의 합계는 0이다.
    - 응답의 ID, 거래 유형, 거래일, 상세 내역 및 선택 속성은 수정 후 거래와 유형별 응답 계약에 일치한다.
    - 응답 금액은 수정 후 금액과 동일한 양수다.
    - 소비, 수입, 환불 거래는 수정 후 금융 계정 ID와 이름, 손익 소분류 ID 및 대분류>소분류 형태의 표시명을 반환하며 `transferMetadata`는 null이다.
    - 이체 거래는 `transferMetadata`에 수정 후 원계정과 목적계정의 ID 및 이름을 올바른 방향으로 반환하며 단일 계정 및 손익 분류 관련 속성은 null이다.
    - 소비 이외의 거래는 `paymentMethod`가 null이며 `isWaste`가 false다.
    - 이체 거래의 `merchant`는 null이다. 기존 헤더에 저장된 거래처가 있더라도 생략한 속성은 유지한다.
- **테스트 형태:** `@ParameterizedTest`

#### 입력 조건

| 후보 ID | 거래 유형 | 기존 계정 | 수정 후 계정 | 양수 분개 | 음수 분개 |
|---|---|---|---|---|---|
| 01 | SPENDING | BANK | CREDIT_CARD | EXPENSE | LIABILITY |
| 01 | SPENDING | CREDIT_CARD | BANK | EXPENSE | ASSET |
| 02 | INCOME_RECEIPT | BANK | 다른 BANK | ASSET | REVENUE |
| 03 | REFUND | CREDIT_CARD | BANK | ASSET | EXPENSE |
| 03 | REFUND | BANK | CREDIT_CARD | LIABILITY | EXPENSE |
| 04 | TRANSFER | BANK → CREDIT_CARD | BANK → 다른 BANK | 목적계정 ASSET | 원계정 ASSET |
| 05 | TRANSFER | BANK → 다른 BANK | LOAN → 기존 목적계정 BANK | 목적계정 ASSET | 원계정 LIABILITY |

#### 추가 입력 및 검증 조건

| 입력 조건 | 기대 결과 |
|---|---|
| 소비 거래의 금융 계정 및 손익 분류 변경, 소수부 2자리 금액 유지 | 변경 참조와 기존 금액으로 분개 및 응답 구성 |
| 수입 거래의 금융 계정, INCOME 소분류 및 금액 변경 | 변경 금액 및 양쪽 참조 반영 |
| 환불 거래의 금융 계정, EXPENSE 소분류 및 금액 변경 | 변경 금액 및 참조 반영, EXPENSE 음수 유지 |
| 이체 목적계정만 변경 | 기존 원계정 및 금액 유지 |
| 이체 원계정만 변경 | 기존 목적계정 및 금액 유지 |

실제 DB 삭제·저장, 신규 분개 ID 발급 및 트랜잭션 원자성은 검증하지 않는다.
