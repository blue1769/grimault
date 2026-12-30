# Authentication API Specification

> 목적: Grimault의 인증(Authentication) 기능, 서비스 접근 통제 및 관련 구현·검증 계약을 정의한다.

설계 의도와 기술 선정 근거는 [Authentication Design](https://github.com/blue1769/grimault/blob/main/docs/authentication-design.md)을 참조한다. 구현에 필요한 규칙은 본 명세에서 정의한다.

## 1. 범위

- Spring Security 기반 애플리케이션 계층 인증·인가.
- ID / Password 및 TOTP의 순차 검증을 통한 MFA.
- 인증 상태 조회, 인증 취소·로그아웃, 명시적 세션 연장 및 CSRF Token 제공.
- Spring Session Redis 기반 인증 상태 관리 및 인증 시도 제한.
- PostgreSQL 기반 사용자 계정 및 자격 증명 검증.
- 기존 금융 API의 공통 접근 통제와 HTTP 보안 정책 적용.
- 인증 관련 오류 처리, 저장소 정합성 및 보안 이벤트 관측.

### 1.1 설계 전제 및 책임 경계

- Grimault는 단일 사용자 서비스이며 복수 브라우저 및 기기에서의 접근을 지원한다.
- 계정당 유효한 인증 완료 세션은 최대 1개로 제한한다.
- 인증 도메인은 금융 도메인과 논리적으로 분리하되 동일 애플리케이션 및 배포 단위를 유지한다.
- 인증·인가 판단은 애플리케이션 경계에서 수행한다. 기존 금융 도메인에 인증 주체나 자격 증명에 대한 의존성을 추가하지 않는다.
- 기존 금융 데이터 모델, 비즈니스 로직 및 정상 응답 계약을 유지한다.
- 서버 세션 및 인증 제한 상태는 Grimault 전용 비영속 Redis 인스턴스 하나에 저장한다.
- 검증된 프레임워크와 표준 규격을 활용하며 독자적인 인증 프로토콜을 도입하지 않는다.

### 1.2 제외 범위

- JWT / Refresh Token, Remember Me 및 자동 재인증.
- 별도 인증 서버, 인증 목적의 API Gateway 및 OAuth Client 관리.
- 회원가입, 계정·자격 증명 관리 API·UI·CLI.
- 다중 사용자 지원, 역할별 인가, 사용자별 금융 데이터 소유권.
- 기기 등록·신뢰 승인 및 Passkey(WebAuthn).
- 실시간 보안 탐지 및 철회 자동화.

계정 등록, 자격 증명 변경·철회·복구 및 운영자 강제 세션 철회는 애플리케이션 외부에서 수행한다.

실제 운영 환경 설정, 운영 스크립트 및 관리 매뉴얼은 별도 운영 프로젝트에서 관리한다. 본 명세는 애플리케이션 구현에 필요한 데이터·세션·저장소 및 보안 로그 계약을 정의한다.

---

## 2. Authentication 도메인 규칙

### 2.1 인증 상태

| 논리적 상태 | ID / Password | TOTP | 금융 API 접근 |
| --- | --- | --- | --- |
| 미인증 (`UNAUTHENTICATED`) | 미검증 | 미검증 | 불가 |
| TOTP 검증 대기 (`MFA_PENDING`) | 검증 완료 | 미검증 | 불가 |
| 인증 완료 (`AUTHENTICATED`) | 검증 완료 | 검증 완료 | 가능 |

- 위 상태 명칭은 프로젝트의 공통 용어(UL) 및 논리적 상태 모델이다. 별도의 Enum 또는 상태 전이 엔진 구현을 강제하지 않는다.
- 비밀번호 검증 사실은 후속 TOTP 검증 요청과 연결한다.
- TOTP 검증 대기 상태와 인증 완료 상태는 동일한 HTTP Session 관리 체계를 활용한다.
- Spring Security의 인증 요소 기반 MFA 메커니즘(`FactorGrantedAuthority`)을 활용한다.
- 금융 API 접근은 단순한 `isAuthenticated()` 여부가 아니라 필수 인증 요소의 충족 여부로 판단한다.
- 별도의 MFA Challenge ID 및 독립 Challenge 저장소를 도입하지 않는다.
- TOTP 검증은 Spring Security의 기본 OTT 로그인과 구분한다.

### 2.2 Behavior 및 접근 조건

| Behavior | 미인증 | TOTP 검증 대기 | 인증 완료 |
| --- | --- | --- | --- |
| ID / Password 검증 | 가능 | 가능 | 불가 |
| TOTP 검증 | 불가 | 가능 | 불가 |
| 인증 상태 조회 | 가능 | 가능 | 가능 |
| 인증 취소 | — | 가능 | — |
| 로그아웃 | — | — | 가능 |
| 인증 상태 만료 | — | 가능 | 가능 |
| 운영자 강제 철회 | — | 가능 | 가능 |

- Behavior는 논리적 기능 단위이며 반드시 Endpoint와 일대일 대응하지 않는다.
- 인증 취소와 로그아웃은 목적을 구분하되 동일 세션 무효화 API 및 구현을 공유한다.
- 시스템 주도 만료 및 운영자 주도 철회를 위한 별도 사용자 API는 제공하지 않는다.
- 인증 도메인은 개별 금융 행위의 의미와 관계없이 공통 접근 조건을 보장한다.
- CSRF Token 조회, 명시적 세션 연장 및 실제 Endpoint 접근 조건은 §6\~7의 계약을 따른다.

### 2.3 상태 전이 및 재요청

| 현재 상태 | 이벤트 | 결과 |
| --- | --- | --- |
| 미인증 | ID / Password 검증 성공 | TOTP 검증 대기 |
| 미인증 | ID / Password 검증 실패 또는 TOTP 요청 | 미인증 유지 |
| TOTP 검증 대기 | TOTP 검증 및 인증 완료 전환 성공 | 인증 완료 |
| TOTP 검증 대기 | TOTP 검증 실패 | 대기 유지(만료·시도 제한 이내) |
| TOTP 검증 대기 | Time Step 소비 커밋 후 인증 완료 전환 실패 | 해당 인증 절차 종료, 미인증 처리 |
| TOTP 검증 대기 | 최초 인증 재요청이 실제 비밀번호 재검증에 진입 | 기존 대기 세션 폐기 후 비밀번호 재검증 |
| TOTP 검증 대기 | 만료·시도 제한 도달에 따른 세션 폐기·취소·철회 | 미인증 |
| 인증 완료 | 동일 세션의 신규 인증 요청 | 요청 거부, 기존 인증 유지 |
| 인증 완료 | 다른 세션의 신규 MFA 완료 | 기존 세션 무효화, 미인증 |
| 인증 완료 | 로그아웃·만료·철회 | 미인증 |

- ID / Password 검증 성공 시 기존 미인증 Session ID가 있다면 갱신하고 이전 식별자를 즉시 무효화한다. 기존 세션이 없다면 신규 발급한다.
- TOTP 검증 성공에 따른 인증 완료 전환 시에도 Session ID를 갱신한다.
- TOTP 검증 대기는 비밀번호 검증 성공 시점부터 300초의 절대 유효기간을 적용한다.
- TOTP 재시도, 인증 상태 조회 및 페이지 갱신으로 대기 유효기간을 연장하지 않는다.
- 비밀번호 인증 요소의 `FactorGrantedAuthority.issuedAt`을 대기 유효기간의 기산 시점으로 사용한다.
- `now < expiresAt`이면 유효하고 `now >= expiresAt`이면 만료다. 서버 시각을 기준으로 판단한다.
- Redis의 물리적 데이터 정리 여부 및 Spring Session의 유휴 만료와 독립적으로 대기 만료를 강제한다.
- 인증 완료 전환 시점에도 대기 유효기간을 충족해야 한다.
- 만료된 대기 세션은 무효화하고 미인증 상태로 처리한다. 별도의 `EXPIRED` 상태를 도입하지 않는다.
- 만료 후 상태 조회는 미인증을 반환하고 TOTP 검증은 거부한다. ID / Password 검증은 새로운 인증 절차로 처리한다.
- 인증 완료 세션에는 900초 유휴 만료를 적용하며 별도의 절대 만료는 도입하지 않는다.
- 인증 완료 상태에서 동일 세션의 두 인증 요소 재검증 요청을 거부하며 기존 인증을 유지한다.
- 만료 또는 Time Step 소비 이후 전환 실패로 종료된 인증 절차는 최초 인증부터 다시 수행한다.
- 로그인 페이지 접근 및 리다이렉트는 프론트엔드의 책임이다.

세션의 상세 생명주기는 §5, 검증 실패 통제는 §4, HTTP 계약은 §7\~15, 저장소 간 전환 정합성은 §16을 따른다.

### 2.4 핵심 불변 조건

- 계정당 유효한 인증 완료 세션은 최대 1개다. 동시 요청에서도 이를 보장한다.
- 다른 브라우저의 TOTP 검증 대기 진입만으로 기존 인증 완료 세션을 폐기하지 않는다.
- 두 인증 요소가 모두 충족되기 전에는 보호 API에 접근할 수 없다.
- TOTP 소비는 자격 증명 단위로 단조 증가하며, PostgreSQL 소비 트랜잭션 커밋 이전에 인증 완료 상태로 전이하지 않는다.
- Time Step 소비 커밋 후 전환에 실패하더라도 소비를 취소하지 않는다.
- 무효화된 세션은 동시 요청이나 저장소 장애·복구 이후에도 부활하지 않아야 한다.
- 실제 자격 증명 변경 또는 계정 비활성화 시 기존 인증 세션을 상태와 관계없이 모두 폐기한다.
- 인증·인가를 보장할 수 없는 요청은 허용하지 않는다(Fail Closed).
- 이미 인가되어 커밋된 금융 트랜잭션의 성공을 후속 세션 갱신 실패로 인해 실패로 변환하지 않는다.

---

## 3. 인증 데이터 모델

### 3.1 인증 상태의 저장 및 전달

| 위치 | 책임 및 정보 |
| --- | --- |
| Client — Cookie | 불투명한 세션 식별자 전달 |
| 전용 비영속 Redis — Spring Session | 세션 생명주기, SecurityContext, CSRF Token |
| 전용 비영속 Redis — 인증 제한 상태 | 실패 횟수, 일시 차단 상태, Rate Limit 카운터 |
| SecurityContext — Authentication | 사용자 식별 정보, 검증된 인증 요소 및 검증 시각 |
| PostgreSQL | 사용자 계정, 영속 자격 증명, TOTP 소비 상태 |

- 세션 식별자에 사용자 정보, 인증 단계, 권한 또는 자격 증명을 직접 포함하지 않는다.
- 서버가 세션을 조회하여 인증 상태를 복원하고 접근 조건을 판단한다.
- 프론트엔드는 세션 식별자를 직접 읽거나 Bearer Token으로 관리하지 않는다.
- 비밀번호 원문·해시, TOTP Secret 및 제출된 TOTP 코드는 세션에 저장하지 않는다.
- 기존 금융 API에 인증 파라미터를 추가하지 않는다.
- Redis 세션과 인증 제한 상태의 Key 범위는 분리한다. 세션 폐기가 인증 제한 상태의 초기화를 의미하지 않는다.
- Redis 직렬화 및 세부 Key 구성은 구현 단계에서 결정한다. 관련 정합성 요구사항은 §16.4를 따른다.

### 3.2 사용자 및 자격 증명 모델

| 논리적 계정 속성 | 책임 |
| --- | --- |
| `id` | 변경되지 않는 내부 사용자 식별자 |
| `username` | 유일성을 보장하는 로그인 식별자 |
| `enabled` | 운영자가 관리하는 계정 활성화 여부 |
| `createdAt` | 계정 생성 시각 |
| `updatedAt` | 계정 정보 변경 시각 |

- 내부 식별자와 로그인 식별자를 분리한다.
- 계정 활성화 여부는 자격 증명과 독립적으로 관리한다.
- 사용자 계정, 비밀번호 자격 증명 및 TOTP 자격 증명은 별도 영속화 모델로 관리한다.
- 사용자와 각 자격 증명의 관계는 1:1이며 자격 증명은 각각 최대 하나만 허용한다.
- 필수 자격 증명이 누락된 계정은 인증 완료 상태로 전이할 수 없다.
- 사용자 프로필, 이메일, 역할, 그룹 및 금융 데이터 소유권 모델은 도입하지 않는다.
- 범용 자격 증명 추상화 또는 상속 구조를 강제하지 않는다.

### 3.3 PostgreSQL 영속화 규칙

기존 금융 도메인의 `public` Schema와 동일한 데이터베이스에 별도 `auth` Schema를 구성한다.

물리적 테이블 구조, 컬럼, 데이터 타입 및 DB 제약 조건은 `sql/auth-schema.sql`을 기준으로 한다.

별도 데이터베이스나 DataSource는 도입하지 않는다. 인증과 금융 도메인 사이에 FK 및 데이터 모델 의존성을 추가하지 않는다.

- 두 자격 증명은 사용자 식별자를 Shared Primary Key로 사용하며 각각 최대 하나만 존재할 수 있다. FK에는 `ON DELETE RESTRICT`를 적용한다.
- 필수 자격 증명의 존재 자체를 강제하는 순환 FK나 별도 Trigger는 도입하지 않는다.
- 최초 계정 등록 시 세 테이블을 단일 트랜잭션으로 구성한다. `is_enabled`는 true, `last_accepted_time_step`은 NULL로 초기화한다.
- 단일 사용자라는 운영 범위를 DB 최대 레코드 수 제한으로 강제하지 않는다.
- `username`은 §4의 동일한 형식 검증 및 정규화를 적용한 값을 저장한다.
- `changed_at`은 자격 증명 최초 등록 또는 마지막 실제 변경 시각이다. 일반적인 인증 성공으로 갱신하지 않는다.
- TOTP 소비 상태의 초기화 및 갱신 규칙은 §4와 §3.6을 따른다.

### 3.4 비밀번호 해시 및 저장 형식

Argon2id v1.3을 사용한다. 다음 값은 초기 구현 정책값이다.

| 파라미터 | 초기 정책값 |
| --- | --- |
| Memory Cost | 65,536 KiB (64 MiB) |
| Iterations | 3 |
| Parallelism | 1 |
| Salt Length | 16 bytes |
| Hash Length | 32 bytes |

- Spring Security의 `Argon2PasswordEncoder`를 활용한다. 안전한 Salt 생성과 해시 검증은 구현체에 위임한다.
- `password_hash`는 알고리즘 식별자, 버전, 비용 파라미터, Salt 및 해시 결과를 포함하는 인코딩 문자열로 저장한다.
- `DelegatingPasswordEncoder`를 활용하며 초기에는 Argon2id만 허용한다. 불필요한 레거시 알고리즘을 등록하지 않는다.
- 실제 배포 환경의 검증 소요 시간 및 동시 검증 시 CPU·메모리 비용을 측정한 뒤 필요한 경우 정책값을 조정한다.
- 고비용 연산의 동시성 및 요청량 제한은 §4의 계약을 따른다.

### 3.5 TOTP Secret 암호화 및 키 로딩

TOTP Secret은 원본 검증이 필요하므로 AES-256-GCM으로 암호화하여 저장한다. 인증에 필요한 시점에만 복호화한다.

| 항목 | 확정값 |
| --- | --- |
| 암호화 알고리즘 | AES-256-GCM |
| 원본 Secret 길이 | 20 bytes |
| 암호화 키 길이 | 32 bytes (256 bits) |
| Nonce 길이 | 12 bytes (96 bits) |
| Authentication Tag 길이 | 16 bytes (128 bits) |
| Padding | NoPadding |
| 구현체 | JCA, `AES/GCM/NoPadding` |

- `secret_ciphertext`: 암호문과 GCM 인증 태그를 함께 저장한다. 20 bytes 원본과 16 bytes Tag로 총 36 bytes다.
- `secret_nonce`: 암호학적으로 안전한 난수로 생성한 12 bytes 값을 저장한다.
- 동일 키로 암호화할 때 Nonce를 재사용하지 않는다. 최초 등록, Secret 교체 및 키 교체에 따른 재암호화 시 새 Nonce를 생성한다.
- 일반 복호화 및 TOTP 검증 시에는 암호문과 Nonce를 변경하지 않는다.
- `key_id`: 암호화에 사용한 외부 키를 식별한다. 실제 키는 DB에 저장하지 않는다.
- Base32는 TOTP 등록·전달을 위한 표현이며 암호화 방식과 구분한다.
- 키는 암호학적으로 안전한 난수 생성기로 애플리케이션 외부에서 생성한다.
- 보호된 외부 키 파일은 Base64 텍스트 형식으로 제공하고, 로딩 시 디코딩 결과가 정확히 32 bytes인지 검증한다.
- 키 파일은 DB·Git·Docker Image·로그에 포함하지 않으며 애플리케이션에는 읽기 전용으로 제공한다.
- 키 원문을 환경변수에 저장하지 않는다. 비밀이 아닌 키 식별자와 파일 경로는 설정으로 전달할 수 있다.
- 필수 키의 누락 또는 잘못된 형식·길이는 애플리케이션 초기화 실패로 처리한다.
- 등록되지 않은 `key_id`, 복호화 또는 인증 태그 검증 실패는 인증 거부로 처리한다. 자격 증명 불일치와 시스템 오류의 구분은 §15를 따른다.
- 임시 키 자동 생성 또는 보호 정책 완화로 우회하지 않는다.
- 원본 Secret을 세션이나 로그에 보관하지 않는다. 독립 Secret 관리 서비스는 초기 범위에서 제외한다.

### 3.6 자격 증명 변경 및 키 교체에 따른 데이터 계약

| 변경 종류 | 유지·갱신 조건 |
| --- | --- |
| 일반 비밀번호 검증 성공 | 기존 자격 증명 및 changed\_at 유지 |
| 일반 TOTP 검증 성공 | 소비 Time Step만 갱신, changed\_at 유지 |
| 실제 비밀번호 변경 | password\_hash 및 changed\_at 갱신 |
| 원본 TOTP Secret 교체 | 암호문·Nonce·key\_id·changed\_at 갱신, 소비 Time Step NULL 초기화 |
| 원본 Secret 변경 없는 키 교체 | 암호문·Nonce·key\_id 갱신, Secret·소비 Time Step·created\_at·changed\_at 유지 |

- 암호문, Nonce 및 key\_id는 동일 트랜잭션에서 함께 갱신한다.
- 암호화 키는 1년 주기 수동 교체를 기본으로 하며 유출 또는 유출 의심 시 즉시 교체한다. 알고리즘 취약점 및 키 관리 인프라 변경 시 필요한 대응을 수행한다.
- 원본 Secret을 유지하는 키 교체는 인증 앱 재등록을 요구하지 않는다.
- 기존 키와 암호문이 함께 유출되었거나 그 가능성을 배제할 수 없다면 원본 Secret도 노출된 것으로 간주한다.
- 키 분실 또는 과거 백업 복원 시 대응 키가 없다면 기존 Secret 복구 대신 신규 키와 Secret을 등록한다.
- 암호화 키 및 이전 키는 별도 백업 대상에서 제외한다. 키 교체 검증 후 기존 키를 폐기한다.
- 과거 DB 백업에서 복구한 자격 증명을 무조건 신뢰하지 않는다. 필요한 경우 재발급 및 세션 폐기를 수행한다.
- 자동 Rotation Job, 무중단 키 교체 및 자동 복구 시스템은 구현하지 않는다.
- 실제 자격 증명 변경에 따른 기존 세션 폐기 조건은 §5.5를 따른다.

구체적인 키 파일 위치, 실행 명령, 운영자 권한 설정 및 복구 절차는 별도 운영 문서에서 관리한다.

---

## 4. 인증 요소 검증 정책

### 4.1 ID / Password 검증

| 항목 | 정책 |
| --- | --- |
| Username 길이 | 1\~100자 |
| Username 허용 문자 | ASCII 영문, 숫자, 점(.), 밑줄(\_), 하이픈(-) |
| Username 정규화 | ASCII 소문자 변환, 대소문자 미구분 |
| Username 공백 | 불허 |
| Password 생성·변경 길이 | 15\~128 Unicode Code Point |
| Password 허용 문자 | Unicode 및 공백 허용 |
| Password 정규화 | NFC (생성·변경·검증 동일 적용) |
| Password 문자 조합 강제·정기 변경 강제 | 미적용 |
| 취약·유출 비밀번호 검사 | 생성·변경 시 수행 |

#### 입력값 처리

- Username은 등록 및 인증 요청에 동일한 형식 검증과 정규화를 적용한다. 정규화된 값을 저장하고 조회하며 유일성을 보장한다.
- 인증 요청에서는 Password 필수 입력 여부와 최대 128 Unicode Code Point 제한을 검증한다. 생성·변경 시의 최소 길이 및 취약·유출 비밀번호 검사를 반복하지 않는다.
- Password는 NFC를 적용하되 앞뒤 공백 제거, 대소문자 변환, 일부 문자열 비교 및 입력 절삭을 하지 않는다.
- 생성·변경 정책은 운영자가 자격 증명을 등록·변경하는 경우에도 동일하게 적용한다.

#### 자격 증명 검증

- 활성 계정 및 존재하는 비밀번호 자격 증명에 대해 §3.4의 Argon2id 기반 `PasswordEncoder.matches()`로 검증한다.
- 검증 성공 시 TOTP 검증 대기 상태로 전이한다.
- 미등록 Username, 비활성 계정, 비밀번호 자격 증명 누락 및 비밀번호 불일치는 동일한 외부 인증 실패로 처리한다. 시스템 장애는 자격 증명 검증 실패와 구분한다.
- 미등록 Username에 대해서도 동일 비용 정책으로 사전 생성한 Dummy Password Hash를 검증한다. 비활성 계정 및 자격 증명 누락 시에도 동등한 비용의 처리 방식을 확보한다.
- 실제 Hash 및 Dummy Hash 검증은 모두 §4.5의 비밀번호 검증 연산 동시성 제한을 적용한다.
- 원본 비밀번호 및 해시는 인증 상태 또는 로그에 보관하지 않는다.

### 4.2 TOTP 규격 및 검증

| 항목 | 확정값 |
| --- | --- |
| 규격 | RFC 6238 (TOTP), RFC 4226 (HOTP) |
| MAC | HMAC-SHA1 |
| 인증 코드 | ASCII 숫자 6자리 문자열 |
| Time Step Size (X) | 30초 |
| 기준 시각 (T0) | Unix Epoch (0) |
| Secret 길이 | 160bit (20 bytes) |
| Secret 생성 | CSPRNG (SecureRandom) |
| 등록·전달 표현 | Base32 (32문자, padding 불필요) |
| 영속화 | 원본 Secret 바이너리를 AES-256-GCM으로 암호화 (§3.5) |

- Google Authenticator와 호환되는 규격을 적용한다.
- TOTP 코드는 정확히 6자리 ASCII 숫자 문자열로 전달하고 선행 0을 보존한다. 숫자 타입 변환이나 공백 제거 등 임의 정규화는 하지 않는다.
- 표준 TOTP 계산은 전용 라이브러리를 활용한다. Spring Security의 OTT 로그인과 구분한다.
- RFC 공식 Test Vector 및 Grimault의 6자리 코드 정책에 대한 검증 기준은 §17을 따른다.

#### 시계 오차 허용 범위

서버의 요청 수신 시각을 기준으로 현재 Time Step을 계산한다.

```txt
T = floor((epochSecond - T0) / X)
X = 30
T0 = 0
```

- 검증 후보는 T-1, T, T+1의 세 구간(전체 90초)으로 한정한다.
- 별도의 동적 시계 오차 보정이나 사용자별 Offset을 저장하지 않는다.
- 시간 범위 충족 여부와 코드 소비 가능 여부는 독립적으로 검증한다.
- TOTP 검증 대기 상태의 절대 만료는 별도로 적용한다. 허용 범위의 TOTP가 일치하더라도 대기 상태가 만료된 경우 인증 완료로 전이할 수 없다.

### 4.3 TOTP 재사용 방지 및 소비

`auth.totp_credential.last_accepted_time_step`에 사용자별 마지막 수락 Time Step을 영속적으로 보관한다.

- 초기값은 NULL이다. 새로 수락하는 Time Step은 마지막 수락 값보다 반드시 커야 한다.
- 동일 Time Step 및 이미 수락한 값보다 과거인 Time Step은 허용 시간 범위에 포함되어도 거부한다.
- 재사용 제한은 브라우저나 세션이 아닌 사용자별 TOTP 자격 증명 단위로 적용한다.
- 동일 코드가 복수의 허용 후보에 일치하면 가장 큰 일치 Time Step을 소비 대상으로 선택한다. 선택한 값의 소비가 실패하더라도 해당 요청에서 다른 후보로 되돌아가 재시도하지 않는다.
- 소비는 PostgreSQL의 원자적인 조건부 UPDATE로 수행하며 별도 소비 이력 테이블 및 소비를 위한 Redis 분산 락은 도입하지 않는다.

개념적 SQL:

```sql
UPDATE auth.totp_credential
SET last_accepted_time_step = :matchedTimeStep
WHERE user_id = :userId
  AND (last_accepted_time_step IS NULL
       OR last_accepted_time_step < :matchedTimeStep);
```

- 갱신 1건이면 소비 성공, 0건이면 소비 실패다.
- 소비 UPDATE의 DB 트랜잭션 커밋 이후에만 인증 완료 상태로 전이할 수 있다. 갱신 0건 또는 커밋 실패 시 전이하지 않는다.
- 소비 커밋 이후 만료 또는 세션 전환 실패가 발생해도 소비를 되돌리지 않는다. 해당 인증 절차는 종료하며 최초 인증부터 다시 수행한다.
- 로그아웃, 세션 만료 및 원본 Secret 변경 없는 키 교체 시 소비 상태를 유지한다. 원본 TOTP Secret 교체 시 NULL로 초기화한다.
- 일반 TOTP 소비는 `changed_at`을 갱신하지 않는다.
- 자격 증명 변경과 소비의 경합은 백엔드 중지 상태의 운영 절차로 통제한다. 소비 트랜잭션 및 세션 전환의 동시성은 §16을 따른다.

### 4.4 인증 실패 횟수 제한 및 일시 차단

인증 요소별 실패 횟수와 차단 상태를 Grimault 전용 비영속 Redis에서 TTL 기반으로 관리한다. 운영자가 관리하는 영속적 계정 활성화 상태(`is_enabled`)와 구분한다.

| 정책 | ID / Password | TOTP |
| --- | --- | --- |
| 계정 단위 실패 제한 | 10회 | 10회 |
| 실패 집계 기간 | 최초 실패부터 15분 | 최초 실패부터 15분 |
| 일시 차단 시간 | 5분 | 5분 |
| TOTP 검증 대기 세션 단위 실패 제한 | 해당 없음 | 5회 (도달 시 폐기) |
| 영구 차단 | 미적용 | 미적용 |

#### 집계 및 초기화

- 각 인증 요소의 실패 횟수 및 일시 차단 상태를 독립적으로 관리한다.
- 해당 요소의 검증 성공, 집계 기간 만료 또는 차단 해제 시 해당 집계 상태를 초기화한다.
- 실패 집계 기간은 최초 실패를 기준으로 고정하며, 차단 상태에서는 실제 자격 증명 검증을 수행하지 않고 차단 시간도 연장하지 않는다.
- 미등록 Username에도 동일한 외부 실패 및 차단 정책을 적용한다.
- TOTP는 계정 단위와 검증 대기 세션 단위의 실패 횟수 제한을 함께 적용한다.
- 인증 취소, 최초 인증 재요청 및 다른 브라우저 사용으로 계정 단위 실패 횟수를 초기화할 수 없다.
- 일반적인 세션 철회 및 백엔드 재시작으로 인증 제한 상태를 초기화하지 않는다. Redis 자체 재시작에 따른 제한 상태 소실은 허용한다.
- 일시 차단으로 기존 인증 완료 세션을 무효화하지 않는다.
- 제한 상태의 진입·갱신·초기화는 원자적으로 수행하고 동시 요청으로 실패 제한을 우회할 수 없도록 검증 진입과 결과 반영의 일관성을 보장한다.

#### 실패 집계 대상

| 처리 결과 | 자격 증명 실패 집계 |
| --- | --- |
| 미등록 Username·비활성 계정·비밀번호 자격 증명 누락·비밀번호 불일치 | 포함 |
| TOTP 자격 증명 누락·코드 불일치·재사용 거부 | 포함 |
| 요청 형식 및 입력값 오류 | 제외 |
| 인증 상태상 허용되지 않는 요청 | 제외 |
| CORS·CSRF 거부 | 제외 |
| 이미 일시 차단된 상태의 요청 | 제외 |
| Rate Limit·Concurrency Limit 거부 | 제외 |
| 시스템 장애 | 제외 |

#### 제한 도달 시 처리

- 일반 검증 실패 및 계정 단위 실패 제한에 도달한 요청 자체는 `401 / INVALID_CREDENTIALS`를 반환한다. 이후 일시 차단 상태의 요청은 `429 / AUTHENTICATION_TEMPORARILY_BLOCKED`를 반환한다.
- TOTP 검증 대기 세션의 실패 횟수가 5회에 도달하면 해당 세션을 폐기하고 `401 / AUTHENTICATION_RESTART_REQUIRED`를 반환한다.
- 계정 단위 제한과 세션 단위 제한에 동시에 도달하면 세션 폐기 및 재인증 요구 응답을 우선하며 계정 단위 차단 정책도 그대로 적용한다.
- 운영자가 일시 차단 상태 및 해당 실패 집계를 수동으로 초기화할 수 있도록 한다. 계정 활성화 상태 변경과 구분하며 별도 관리 API·UI·CLI는 제공하지 않는다.

### 4.5 요청 빈도 및 비밀번호 검증 연산 제한

Failure Limit, Rate Limit 및 Concurrency Limit은 서로 다른 책임으로 구분한다.

| 제한 범위 | ID / Password | TOTP |
| --- | --- | --- |
| IP별 요청 수 | 10회/분 | 20회/분 |
| 애플리케이션 전체 요청 수 | 30회/분 | 60회/분 |
| 요청량 제한 방식 | 60초 Fixed Window (Redis) | 60초 Fixed Window (Redis) |
| 전체 동시 검증 연산 | 최대 2건 (초기 정책값) | 별도 고비용 연산 제한 없음 |

#### Rate Limit

- CORS 선행 검증을 통과한 두 인증 요소 검증 Endpoint의 실제 요청을 각각 IP별 및 애플리케이션 전체 요청량에 집계한다.
- 요청의 성공 여부 및 입력 유효성과 관계없이 집계한다.
- 유효한 Preflight 및 CORS 거부 요청은 집계하지 않는다.
- CSRF 실패, 인증 상태에 따른 거부, 입력 오류, 일시 차단 및 연산 동시성 제한으로 거부된 요청도 집계한다.
- 요청량 한도 초과 시 대기 없이 즉시 `429 / AUTHENTICATION_RATE_LIMIT_EXCEEDED`로 거부한다.
- 신뢰하는 Reverse Proxy 및 전달 경계를 통해 Client IP를 식별한다. 구체적인 신뢰 범위는 §6을 따른다.
- 요청량 제한 상태는 자격 증명 실패 횟수와 독립적으로 관리한다.

#### Concurrency Limit

- 초기 단일 JVM에서 Semaphore 기반 전체 비밀번호 검증 연산 동시성 제한을 적용한다.
- 실제 Argon2id 연산 직전에 Permit을 획득한다. Dummy Hash 검증도 포함한다.
- Permit 획득 실패 시 대기 없이 `503 / AUTHENTICATION_BUSY`로 거부한다.
- 검증 완료 및 예외 발생 시에도 반드시 Permit을 반환한다.
- 별도의 대기 큐 및 분산 Semaphore는 도입하지 않는다.
- 실패 제한 및 차단 상태와 동시 실행 중인 검증의 정합성을 보장한다.
- 실제 배포 환경에서 Argon2id 검증 시간과 동시 실행 부하를 측정한 뒤 초기 연산 정책값을 조정할 수 있다.

### 4.6 공통 검증 순서

복수 거부 조건이 존재하는 경우 다음 순서에 따라 해당 요청에 적용되는 단계만 실행한다.

```txt
CORS
 → Rate Limit (인증 요소 검증 Endpoint)
 → CSRF (보호 Method)
 → 인증 상태 및 접근 조건
 → 요청 형식·입력값
 → 인증 요소별 일시 차단
 → 비밀번호 검증 연산 진입 제한 (해당 시)
 → 자격 증명 검증 및 성공·실패 상태 반영
```

최초 거부 조건에서 후속 검증 및 비즈니스 처리를 중단한다. 단계별 HTTP 응답 및 상세 우선순위는 §15를 따른다.

Redis Key의 세부 구성과 제한 상태의 원자적 갱신 방식은 구현 단계에서 결정한다. 시스템 장애 및 저장소 재시작에 따른 제한 상태의 처리는 §16.4를 따른다.

---

## 5. 세션 생명주기

### 5.1 상태별 만료 정책

| 항목 | TOTP 검증 대기 | 인증 완료 |
| --- | --- | --- |
| 만료 방식 | 절대 만료 | 유휴 만료 |
| 유효기간 | 300초 | 900초 |
| 기산 시점 | 비밀번호 검증 성공 | 인증 완료 |
| 유효 세션 접근에 따른 연장 | 불가 | 가능 |
| 명시적 연장 | 불가 | 가능 |
| 만료 후 처리 | 세션 무효화 및 최초 인증 | 세션 무효화 및 최초 인증 |

#### TOTP 검증 대기

- §2.3의 절대 만료 계약을 적용한다.
- 인증 상태 조회, TOTP 재시도 및 페이지 갱신으로 유효기간을 변경하지 않는다.
- Spring Session의 유휴 만료나 Redis의 물리적 정리 여부와 독립적으로 대기 유효기간을 강제한다.
- 인증 완료 전환 시점에도 대기 유효기간을 충족해야 한다.

#### 인증 완료

- Spring Session의 기본 세션 접근 기제를 활용하여 900초 유휴 만료를 적용한다. 별도의 절대 만료는 도입하지 않는다.
- 유효한 세션 접근 및 사용자의 명시적인 연장 요청에 따라 만료 시각을 갱신한다.
- 자동 Keep-Alive 및 세션 유지 목적의 주기적 폴링은 제공하지 않는다.
- 만료된 세션의 연장 또는 복원은 허용하지 않는다. 최초 인증부터 다시 수행한다.
- 서버 측 유효성 판단을 최종 기준으로 삼는다. 클라이언트에 전달하는 만료 예정 시각은 UX 보조 정보다.
- 만료 예정 1분 전 사용자 안내, 계속 사용 여부에 따른 명시적 연장 및 탭 활성화 시 인증 상태 확인은 §6의 프론트엔드 연동 계약을 따른다.

### 5.2 동시 세션 허용 정책

- 계정당 유효한 인증 완료 세션은 최대 1개다.
- 다른 브라우저 및 기기에서 독립적으로 인증 절차를 시작할 수 있다.
- 다른 세션의 TOTP 검증 대기 진입은 기존 인증 완료 세션에 영향을 주지 않는다.
- 새로운 MFA 완료 시 기존 인증 완료 세션을 무효화한다. 기존 기기의 직접 로그아웃을 요구하지 않는다.
- 동시 인증 완료 요청에서도 최대 1개라는 불변 조건을 보장한다.
- 신규 인증에 따른 기존 세션 폐기는 세션 탈취 탐지 기능이 아니다. 운영자 강제 철회는 별도로 유지한다.
- 기존 세션 폐기와 신규 완료 세션 저장의 순서 및 동시성·실패 처리 계약은 §16을 따른다.

### 5.3 Session ID 갱신

| 이벤트 | Session ID 처리 |
| --- | --- |
| ID / Password 검증 성공 — 기존 세션 없음 | 신규 발급 |
| ID / Password 검증 성공 — 기존 미인증 세션 존재 | 갱신 |
| TOTP 검증 성공 및 인증 완료 전환 | 갱신 |
| TOTP 검증 실패 — 재시도 허용 범위 내 | 유지 |
| 일반적인 서비스 이용 요청 | 유지 |
| 유휴 만료 시간 연장 | 유지 |

- 유효한 TOTP 검증 대기 상태에서 ID / Password 재요청 시 §11.2의 선행 검증을 모두 통과하고 실제 비밀번호 재검증에 진입하기 직전에 기존 대기 세션을 폐기한다.
- Session ID 갱신 시 이전 식별자는 유예 기간 없이 즉시 무효화한다.
- Spring Security의 Session Fixation 방어 및 Spring Session을 활용한다.
- 자체 세션 식별자 생성 및 주기적 갱신 메커니즘은 도입하지 않는다.

### 5.4 세션 무효화 및 Cookie 정리

| 대상 상태 | 세션 폐기 조건 |
| --- | --- |
| TOTP 검증 대기 | 최초 인증 재요청의 실제 재검증 진입 직전 (§11.2) |
| TOTP 검증 대기 | 300초 절대 만료, 세션 단위 TOTP 실패 제한 도달, 인증 취소 |
| TOTP 검증 대기 | Time Step 소비 커밋 후 인증 완료 전환 실패 |
| 인증 완료 | 900초 유휴 만료, 로그아웃, 다른 세션의 신규 MFA 완료 |
| TOTP 검증 대기 및 인증 완료 | 운영자 강제 철회, 실제 자격 증명 변경, 계정 비활성화 |

- 서버에서 세션을 무효화하며 Cookie 제거 여부와 관계없이 무효화된 Session ID로 인증 상태를 복원할 수 없어야 한다.
- 현재 브라우저에 HTTP 응답을 전달할 수 있는 시점에 응답 헤더를 통해 Cookie를 제거한다. Cookie 속성 및 제거 계약은 §6을 따른다.
- 서버 주도 만료, 다른 세션의 신규 MFA 완료 또는 운영자 강제 철회 시 서버 무효화와 해당 브라우저의 Cookie 제거가 동시에 완료될 것을 요구하지 않는다.
- 프론트엔드에서 인증 Cookie를 직접 삭제하는 로직은 도입하지 않는다.
- 동시 요청의 지연 저장 또는 Redis 장애·복구로 무효화된 세션이 다시 유효해지지 않아야 한다. 세부 구현 및 검증은 §16\~17을 따른다.
- 세션 폐기는 일반적인 인증 제한 상태 초기화와 구분한다.

### 5.5 자격 증명 변경·계정 상태 변경 및 운영자 강제 철회

| 이벤트 | 기존 인증 세션 처리 |
| --- | --- |
| 실제 비밀번호 변경 | 전량 폐기 |
| 원본 TOTP Secret 교체 | 전량 폐기 |
| 계정 비활성화 | 전량 폐기 |
| 원본 Secret 변경 없는 정기 암호화 키 교체 | 유지 |
| 인증 실패에 따른 일시 차단 | §4.4의 제한 정책 적용, 기존 인증 완료 세션 유지 |

- 전량 폐기는 해당 계정의 TOTP 검증 대기 및 인증 완료 세션을 모두 대상으로 한다.
- 보안 사고 대응으로 원본 TOTP Secret을 교체하는 경우도 동일하게 전량 폐기하며 최초 인증을 다시 요구한다.
- PostgreSQL의 자격 증명·계정 정보 변경 및 Redis 세션 철회를 함께 수행하는 것을 운영 절차의 필수 조건으로 한다.
- 백엔드 중지 상태에서 변경과 폐기를 수행하여 신규 인증과의 경합을 제거한다.
- 운영자 강제 철회는 자격 증명 변경 없이 모든 TOTP 검증 대기 및 인증 완료 세션을 폐기하는 행위다. 특정 세션 선별 철회 기능은 제공하지 않는다.
- 강제 철회는 백엔드 중지 상태에서 수행하며 자격 증명, 계정 활성화 상태, 계정 단위 실패 횟수, 일시 차단 및 Rate Limit 카운터를 유지한다. Redis 전체 초기화나 재시작으로 일반적인 강제 철회를 대체하지 않는다.
- 변경에 따른 필수 세션 폐기 또는 강제 철회의 성공을 확인할 수 없으면 재기동을 보류한다. 구체적인 운영 절차는 별도 운영 문서에서 관리한다.
- 자격 증명 관리 API·UI·CLI는 제공하지 않는다.

---

## 6. HTTP 보안 및 접근 통제

### 6.1 Cookie 계약

Spring Session의 Cookie 기반 세션 식별자 전달 체계를 사용한다. TOTP 검증 대기 및 인증 완료 상태에 동일한 Cookie 명칭과 속성을 적용한다.

| 항목 | 정책 |
| --- | --- |
| Name | `__Host-SESSION` |
| Secure | true |
| HttpOnly | true |
| SameSite | Strict |
| Domain | 미지정 (Host-only) |
| Path | / |
| Max-Age | 미지정 (삭제 시에만 0) |
| Expires | 미지정 (일반 발급 시) |

- `__Host-` Prefix의 요구 조건을 충족하도록 HTTPS, Secure, Domain 미지정 및 Path=/를 적용한다.
- 발급 호스트에만 Cookie를 귀속시킨다. Path를 독립적인 보안 경계로 취급하지 않는다.
- Session ID 발급 및 갱신은 `Set-Cookie` 응답 Header를 통해 전달한다.
- 세션 식별자 전달 수단은 Cookie로 한정한다. Authorization Header 및 URL Parameter 등을 통한 전달은 허용하지 않는다.
- 프론트엔드는 인증 Cookie를 직접 읽거나 조작하지 않는다.
- Cookie의 존속 여부 및 브라우저 세션 복원 동작과 무관하게 §5의 서버 측 만료 정책을 강제한다.
- Cookie 삭제 시 동일 명칭·Host·Path 및 Prefix 조건을 충족하는 Set-Cookie 응답에 Max-Age=0을 지정한다.
- 서버에서 무효화된 세션은 Cookie가 남아 있더라도 인증 상태를 복원할 수 없어야 한다.
- Spring Session의 `DefaultCookieSerializer` 등 표준 구성 기능을 활용한다.

### 6.2 CSRF 방어

Spring Security의 CSRF 검증을 활성화한다. 인증·인가 판단과 요청 위조 방지는 독립적인 책임으로 취급한다.

| 항목 | 정책 |
| --- | --- |
| Token Repository | HttpSessionCsrfTokenRepository |
| 저장 위치 | HTTP Session (Spring Session Redis) |
| Token 생성 | 프레임워크가 생성하는 세션별 예측 불가능한 난수 값 |
| 전달 | 전용 조회·발급 API의 JSON 응답 |
| 클라이언트 보관 | 프론트엔드 메모리 |
| 요청 전달 Header | X-CSRF-TOKEN |
| 검증 실패 | 403 / INVALID\_CSRF\_TOKEN |

#### Token 생명주기

- 최초 페이지 초기화 시 전용 API를 통해 Token을 조회·발급한다.
- 미인증 상태에서도 최초 인증 요청을 보호하기 위해 Token 발급 및 이를 위한 HTTP Session 생성을 허용한다.
- 동일 인증 단계에서 유효한 Token을 재사용한다. 페이지 갱신, 탭 활성화 및 일반 API 요청마다 신규 Token을 생성하지 않는다.
- ID / Password 검증 성공 및 TOTP 검증 성공 시 기존 Token을 무효화한다. 프론트엔드는 각 인증 단계 전환 이후 새 Token을 획득한다.
- Session ID 갱신과 CSRF Token 무효화는 별개의 요구사항이며 모두 보장한다.
- 인증 취소, 로그아웃 및 세션 폐기 시 기존 Token도 무효화된다.
- Token은 매 요청마다 소비하는 일회용 증표가 아니다. Spring Security의 Token 표현 및 검증 메커니즘을 사용하며 프론트엔드는 전달받은 값을 그대로 요청 Header에 첨부한다.

#### 검증 범위 및 실패 처리

- Spring Security의 기본 CSRF 보호 범위를 유지한다. GET, HEAD, OPTIONS 및 프레임워크의 기본 Safe Method 예외는 검증 대상에서 제외한다.
- POST, PUT, PATCH, DELETE 등 비안전 Method는 검증한다.
- ID / Password 검증, TOTP 검증, 인증 취소·로그아웃, 명시적 세션 연장 및 금융 데이터 상태 변경 요청에도 동일하게 적용한다.
- 별도의 CSRF 예외 API를 도입하지 않는다. CSRF 검증 제외는 인증·인가 제외를 의미하지 않는다.
- 조회 API에 명시적인 비즈니스 상태 변경을 연결하지 않는다.
- Token 누락 또는 불일치 시 요청을 거부하고 비즈니스 로직을 실행하지 않는다.
- CSRF 검증 실패 자체로 유효한 인증 세션을 폐기하거나 자격 증명 검증 실패 횟수를 증가시키지 않는다.
- 프론트엔드는 필요한 경우 인증 상태 확인 및 Token 재획득을 수행한다. 실패한 상태 변경 요청을 자동으로 재전송하지 않는다.

전용 API 및 응답 DTO는 §7\~14, 공통 오류 응답과 거부 조건 우선순위는 §15를 따른다.

### 6.3 Origin 및 CORS

프론트엔드와 백엔드를 독립 Origin으로 제공하되 Same-site / Cross-origin 관계를 유지한다.

- API 호스트로 서비스를 식별하고 기존 금융 API의 URI Path를 유지한다. 별도의 /api Prefix를 추가하지 않는다.
- 인증 Cookie는 §6.1에 따라 API 호스트에만 귀속시킨다.
- Spring Security 및 Spring Framework의 표준 CORS 처리 기능을 활용한다. 독자적인 Origin 검증 필터를 도입하지 않는다.

| 항목 | 정책 |
| --- | --- |
| Allowed Origins | 환경별로 명시한 프론트엔드 Origin의 정확한 허용 목록 |
| Allowed Methods | GET, HEAD, POST, PUT, PATCH, DELETE |
| Allowed Headers | Content-Type, X-CSRF-TOKEN |
| Allow Credentials | true |
| Exposed Headers | X-Session-Expires-At |
| Max Age | 600초 |
| 적용 범위 | 백엔드 전체 경로 (/\*\*) |

- Origin은 정확히 일치하는 허용 목록으로 관리한다. Wildcard 및 다른 서비스 Origin을 허용하지 않는다.
- 실제 환경별 Origin 값은 배포 설정에서 관리한다.
- 프론트엔드는 Cross-origin API 요청 시 Credentials 포함을 명시한다(fetch 기준 `credentials: 'include'`).
- SameSite=Strict는 Cross-site 요청에 대한 Cookie 전송 제한이다. Same-site / Cross-origin 요청까지 차단하지 않으므로 CSRF 및 CORS 정책을 별도로 적용한다.
- CORS 허용 결과는 인증·인가 및 CSRF 검증을 대체하지 않는다.

#### CORS Preflight 및 거부 처리

- OPTIONS Method, Origin 및 Access-Control-Request-Method Header의 존재를 기준으로 Preflight를 식별한다. 일반 OPTIONS 요청과 구분한다.
- Preflight에 인증 Cookie 및 CSRF Token을 요구하지 않는다.
- 유효한 Preflight는 CORS 처리 후 정상 종료하며 후속 인증 검증 및 비즈니스 로직을 실행하지 않는다.
- CORS 처리는 Rate Limit, CSRF, 인증·인가 검증에 선행한다.
- 허용되지 않은 CORS 요청은 403 / FORBIDDEN으로 거부하고 비즈니스 로직을 실행하지 않는다. 브라우저의 CORS 제한에 의해 오류 응답을 읽지 못할 수 있다.
- Origin Header 부재 자체를 접근 거부 사유로 삼지 않는다. Postman 등 비브라우저 클라이언트에도 실제 요청의 인증·인가 및 CSRF 정책을 적용한다.
- Preflight 허용 결과는 600초 동안 브라우저 캐싱을 허용한다. Preflight 생략 여부는 실제 요청의 인증·인가, CSRF 및 서버 세션 만료 정책에 영향을 주지 않는다.

### 6.4 외부 접근 및 Reverse Proxy 신뢰 경계

- 외부 접근은 HTTPS로 한정하며 TLS 종단은 Reverse Proxy가 담당한다.
- 격리된 내부 네트워크에서 Reverse Proxy와 애플리케이션 간 HTTP 통신을 허용한다.
- 운영 백엔드에 대한 직접 외부 접근을 차단한다.
- Reverse Proxy는 외부에서 전달된 Forwarded 및 X-Forwarded 계열 Header를 제거하고 원래 요청 정보(Scheme, Host, Port, Client IP)를 신뢰 가능한 값으로 재구성한다.
- 백엔드는 신뢰하는 Reverse Proxy를 통해 전달된 정보만 사용한다. 외부 요청자가 지정한 전달 Header를 그대로 신뢰하지 않는다.
- §4.5의 IP별 Rate Limit은 해당 신뢰 경계를 통해 식별한 Client IP를 기준으로 적용한다.
- Spring Boot 및 Tomcat의 표준 Proxy 연동 기능을 우선 활용한다.

실제 호스트명, 인증서 관리 및 네트워크·Reverse Proxy 구성값은 운영 환경 설정에서 관리한다.

### 6.5 보호 및 공개 리소스

백엔드 API는 기본적으로 인증 완료 상태를 요구하며 인증 절차에 필요한 접근 예외만 명시적으로 허용한다.

| 리소스 / Behavior | 미인증 | TOTP 검증 대기 | 인증 완료 |
| --- | --- | --- | --- |
| CSRF Token 조회·발급 | 가능 | 가능 | 가능 |
| 인증 상태 조회 | 가능 | 가능 | 가능 |
| ID / Password 검증 | 가능 | 가능 | 불가 |
| TOTP 검증 | 불가 | 가능 | 불가 |
| 인증 취소 | 불가 | 가능 | 불가 |
| 로그아웃 | 불가 | 불가 | 가능 |
| 명시적 세션 연장 | 불가 | 불가 | 가능 |
| 금융 API 전체 | 불가 | 불가 | 가능 |

- 프론트엔드 HTML, JavaScript, CSS 등 정적 리소스는 공개한다.
- 인증 상태에 따른 페이지 접근 및 리다이렉트는 프론트엔드의 책임이다. 금융 데이터 접근 통제는 백엔드에서 강제한다.
- 기본 보호 정책은 신규 금융 API에도 동일하게 적용한다.
- 운영·관리용 리소스는 외부 공개 범위에 포함하지 않는다.
- 유효한 CORS Preflight 처리 및 CSRF 검증 예외는 리소스의 인증·인가 예외와 구분한다.
- 미인증 금융 API 접근은 401 / AUTHENTICATION\_REQUIRED, TOTP 검증 대기 상태의 금융 API 접근은 403 / MFA\_REQUIRED로 거부한다. 선행 검증 및 상세 우선순위는 §15를 따른다.
- 실제 Endpoint, HTTP Method 및 상태별 접근 계약은 §7\~14를 따른다.

### 6.6 프론트엔드 인증 상태 관리 계약

#### 상태 확인 및 만료 시각 전달

- 최초 페이지 진입, 새로고침 및 브라우저 탭 활성화 시 서버의 인증 상태를 확인한다.
- 인증 단계 변경 시 인증 상태 및 CSRF Token을 갱신한다.
- 주기적인 인증 상태 조회 및 자동 Keep-Alive를 수행하지 않는다.
- 백엔드는 유효한 인증 세션 응답에 서버 기준 만료 예정 시각을 `X-Session-Expires-At` HTTP 응답 Header로 전달한다.
- 만료 예정 시각은 ISO 8601 UTC 문자열(Z 접미사)로 전달한다. 예: `2026-12-28T12:45:00Z`.
- 프론트엔드는 전달받은 만료 예정 시각으로 타이머를 갱신한다. 기존 금융 API 응답 DTO는 변경하지 않는다.
- CORS Exposed Headers에 X-Session-Expires-At을 포함한다.

#### 만료 안내 및 명시적 연장

- 인증 완료 세션의 만료 예정 1분 전에 사용자에게 계속 사용 여부를 안내한다.
- 사용자가 명시적으로 연장하고 서버가 유효한 세션의 연장을 성공적으로 처리한 경우 반환된 만료 예정 시각으로 타이머를 갱신한다.
- 사용자 응답이 없으면 자동 연장하지 않는다.
- 클라이언트 타이머상 만료된 경우 작업을 제한한다. 실제 인증 상태는 서버 응답을 최종 기준으로 판단한다.
- 만료된 세션은 연장할 수 없으며 최초 인증부터 다시 수행한다.
- 기존 인증 상태 소실이 확인되면 일반적인 세션 종료 안내 후 로그인 페이지로 이동한다.
- 유휴 만료, 다른 세션의 신규 MFA 완료 및 운영자 강제 철회 등을 별도로 구분하지 않는다. 종료 원인 추적 기능 및 실시간 알림을 도입하지 않는다.

#### 금융 요청 성공 이후 세션 갱신 실패

- 금융 트랜잭션 커밋 후 Redis 유휴 만료 갱신에만 실패한 경우 기존 금융 API의 정상 성공 응답을 유지한다.
- 확정할 수 없는 X-Session-Expires-At Header는 생략한다.
- 프론트엔드는 거래 성공을 그대로 반영하되 세션 연장에 성공한 것으로 간주하지 않는다. 만료 안내 타이머를 임의로 갱신하지 않으며 필요한 경우 인증 상태를 확인한다.
- 세션 갱신 실패만을 이유로 성공한 금융 요청을 재전송하지 않는다.
- 후속 요청의 인증·인가 판단은 독립적으로 수행한다. 서버 측 트랜잭션 및 오류 처리 계약은 §15\~16을 따른다.

---

## 7. API 구성

인증 API의 Namespace는 `/authentication`으로 한다. 별도의 `/api` Prefix는 사용하지 않는다.

| 기능 | Endpoint | 정상 HTTP Status |
| --- | --- | --- |
| CSRF Token 조회·발급 | GET /authentication/csrf | 200 OK |
| 인증 상태 조회 | GET /authentication/status | 200 OK |
| ID / Password 검증 | POST /authentication/password | 200 OK |
| TOTP 검증 | POST /authentication/totp | 200 OK |
| 인증 취소 및 로그아웃 | DELETE /authentication/session | 204 No Content |
| 명시적 세션 연장 | POST /authentication/session/extend | 204 No Content |

### 7.1 상태별 접근 조건

| Endpoint | 미인증 | TOTP 검증 대기 | 인증 완료 |
| --- | --- | --- | --- |
| GET /authentication/csrf | 가능 | 가능 | 가능 |
| GET /authentication/status | 가능 | 가능 | 가능 |
| POST /authentication/password | 가능 | 가능 | 불가 |
| POST /authentication/totp | 불가 | 가능 | 불가 |
| DELETE /authentication/session | 불가 | 가능 | 가능 |
| POST /authentication/session/extend | 불가 | 불가 | 가능 |
| 금융 API 전체 | 불가 | 불가 | 가능 |

- 인증 취소와 로그아웃은 논리적 Behavior를 구분하되 현재 세션을 폐기하는 공통 Endpoint를 사용한다.
- 시스템 주도 만료 및 운영자 강제 철회를 위한 사용자용 Endpoint는 제공하지 않는다.
- 만료 또는 철회된 세션은 미인증으로 처리한다.
- HTTP Session의 존재만으로 인증 상태 또는 접근 권한이 성립하지 않는다.
- 접근 조건은 §6의 HTTP 보안 정책 및 §15의 공통 거부 우선순위를 적용한다.

---

## 8. 공통 요청·응답 모델

### 8.1 Request DTO

| DTO | Field | JSON Type | 필수 여부 및 검증 |
| --- | --- | --- | --- |
| PasswordVerificationRequest | username | String | 필수, §4.1 |
| PasswordVerificationRequest | password | String | 필수, §4.1 |
| TotpVerificationRequest | code | String | 필수, 정확히 6자리 ASCII 숫자 (§4.2) |

- ID / Password 및 TOTP 검증의 요청 Body는 JSON으로 전달한다.
- Username 형식 검증·정규화 및 Password 정규화는 §4.1을 따른다.
- 비밀번호 검증 요청에 생성·변경 시의 최소 길이 및 취약·유출 비밀번호 검사 정책을 반복 적용하지 않는다.
- TOTP 코드는 문자열로 전달하며 선행 0을 보존한다.
- 나머지 네 Endpoint는 Request Body를 요구하지 않는다.

### 8.2 Response DTO

| DTO | Field | JSON Type | 의미 |
| --- | --- | --- | --- |
| AuthenticationStatusResponse | status | String (Enum) | 서버가 판단한 논리적 인증 상태 |
| CsrfTokenResponse | token | String | 요청 Header에 첨부할 CSRF Token 값 |

`AuthenticationStatusResponse.status`의 canonical value는 다음 세 가지다.

| 값 | 의미 |
| --- | --- |
| UNAUTHENTICATED | 미인증 |
| MFA\_PENDING | TOTP 검증 대기 |
| AUTHENTICATED | 인증 완료 |

- 외부 상태 값은 위 세 가지로 표준화한다. 내부에 별도 인증 상태 Enum이나 상태 전이 엔진 구현을 강제하지 않는다.
- 사용자 UUID, 로그인 식별자, Session ID, Access Token 및 Refresh Token은 인증 상태 응답 Body에 포함하지 않는다.
- CSRF Token은 전용 API의 JSON 응답으로만 제공한다.
- 실패 응답은 기존 공통 ErrorResponse 구조를 사용한다. 세부 계약은 §15를 따른다.

### 8.3 Endpoint별 요청 및 응답 모델

| Endpoint | Request Body | 정상 Response Body |
| --- | --- | --- |
| GET /authentication/csrf | — | CsrfTokenResponse |
| GET /authentication/status | — | AuthenticationStatusResponse |
| POST /authentication/password | PasswordVerificationRequest | AuthenticationStatusResponse |
| POST /authentication/totp | TotpVerificationRequest | AuthenticationStatusResponse |
| DELETE /authentication/session | — | — |
| POST /authentication/session/extend | — | — |

DELETE /authentication/session 및 POST /authentication/session/extend의 정상 응답은 204 No Content이며 Response Body를 제공하지 않는다.

### 8.4 공통 HTTP Header 및 Cookie

- Session ID의 발급·갱신·삭제는 §6.1의 Cookie 계약을 따른다. JSON 응답 Body에 Session ID를 포함하지 않는다.
- CSRF 보호 대상 요청에는 §6.2의 `X-CSRF-TOKEN` Header를 적용한다.
- 유효한 인증 세션 응답에는 §6.6의 `X-Session-Expires-At` Header로 서버 기준 만료 예정 시각을 전달한다.
- 명시적 세션 연장 성공 응답에는 갱신된 만료 예정 시각을 제공한다.
- 세션 만료 예정 시각은 응답 Body에 별도로 포함하지 않는다.
- 401 응답의 WWW-Authenticate 및 공통 오류 Header 계약은 §15를 따른다.
- CORS 및 CSRF 거부, 상태별 접근 거부, 입력값 검증 및 인증 제한의 공통 우선순위는 §4.6 및 §15를 따른다.

---

## 9. CSRF Token 조회·발급

### GET /authentication/csrf

미인증 상태를 포함한 모든 논리적 인증 상태에서 호출할 수 있다.

### 9.1 처리 규칙

- §6.2의 세션 결부 CSRF Token을 조회한다.
- 유효한 Token이 있으면 재사용한다. 없으면 프레임워크의 Token 생성 기능으로 발급한다.
- Token의 생성 및 문자열 표현은 Spring Security의 표준 구현에 위임하며, 별도의 형식이나 길이를 강제하지 않는다.
- 미인증 상태에서도 Token 발급에 필요한 HTTP Session 생성을 허용한다. 세션 생성 자체는 비밀번호 검증 성공 또는 인증 완료를 의미하지 않는다.
- 인증 요소 검증 성공으로 기존 Token이 무효화된 경우 새 Token을 발급할 수 있어야 한다.
- Token을 인증 요소로 취급하지 않으며 인증 상태를 상향 전이하지 않는다.
- TOTP 검증 대기 상태의 절대 만료를 연장하지 않는다.
- 기존 유효 세션의 생명주기는 §5를 따른다.

### 9.2 HTTP 계약

- Request Body: 없음.
- 정상 응답: 200 OK.
- Response DTO: CsrfTokenResponse.

```json
{
  "token": "..."
}
```

Token 값은 프론트엔드가 상태 변경 요청의 X-CSRF-TOKEN Header에 그대로 첨부한다.

### 9.3 예외 처리

인증 상태에 따른 접근 거부 조건은 없다. CORS 거부 및 Token 조회·생성·세션 저장 과정의 시스템 오류는 §15의 공통 계약을 따른다.

---

## 10. 인증 상태 조회

### GET /authentication/status

미인증 상태를 포함한 모든 논리적 인증 상태에서 호출할 수 있다.

### 10.1 처리 규칙

- 서버 측 세션과 필수 인증 요소의 충족 여부로 현재 논리적 인증 상태를 판단한다.
- 유효한 인증 세션이 없거나 만료·철회된 경우 미인증으로 처리한다.
- 미인증 상태 조회는 정상적인 조회 행위이며 인증 오류로 취급하지 않는다.
- TOTP 검증 대기의 절대 만료를 독립적으로 검사하며 조회로 연장하지 않는다.
- 인증 상태 조회는 인증 요소 검증이나 새로운 인증 절차 시작을 의미하지 않는다.
- 인증 완료 세션의 유휴 만료 갱신은 §5를 따른다.
- 저장소 장애로 인증 상태의 유효성을 판단할 수 없는 경우 정상 미인증 응답으로 대체하지 않고 공통 시스템 오류 계약을 적용한다.

### 10.2 HTTP 계약

- Request Body: 없음.
- 정상 응답: 200 OK.
- Response DTO: AuthenticationStatusResponse.

```json
{
  "status": "UNAUTHENTICATED"
}
```

서버의 실제 판단에 따라 UNAUTHENTICATED, MFA\_PENDING, AUTHENTICATED 중 하나를 반환한다.

### 10.3 예외 처리

인증 상태에 따른 접근 거부 조건은 없다. CORS 및 시스템 오류는 §15의 공통 계약을 따른다.

---

## 11. ID / Password 검증

### POST /authentication/password

### 11.1 요청 계약

Request DTO: PasswordVerificationRequest.

```json
{
  "username": "example",
  "password": "example-password"
}
```

입력값 검증 및 정규화는 §4.1을 따른다.

### 11.2 처리 규칙

- 미인증 또는 TOTP 검증 대기 상태에서 호출할 수 있다.
- 인증 완료 상태에서는 요청을 거부하고 기존 인증 상태를 유지한다.
- 만료·철회된 대기 세션은 미인증으로 처리한다.
- §4.6의 공통 검증 순서에 따라 적용 대상 검증을 수행한다.
- 유효한 TOTP 검증 대기 상태에서 최초 인증을 재요청할 때 CORS, Rate Limit, CSRF, 접근 조건, 입력값, 일시 차단 및 비밀번호 검증 연산 Permit 획득 등 적용되는 선행 검증을 모두 통과한 뒤 실제 비밀번호 재검증에 진입하기 직전에 기존 대기 세션을 폐기한다.
- 선행 검증에서 거부된 경우 아직 유효한 기존 대기 세션을 유지하며 절대 유효기간은 연장하지 않는다. 독립적인 만료·철회 조건은 그대로 적용한다.
- §4.1, §4.4 및 §4.5의 자격 증명 검증, 실패 횟수 제한, 요청량 제한 및 연산 동시성 제한을 적용한다.
- 자격 증명 검증 성공 시 비밀번호 인증 요소를 부여하고 TOTP 검증 대기 상태로 전이한다.
- §5.3에 따라 세션 식별자를 신규 발급 또는 갱신하고 이전 식별자를 무효화한다.
- 비밀번호 검증 성공 시점부터 300초의 절대 유효기간을 적용한다.
- 기존 CSRF Token을 무효화하며 클라이언트가 새 Token을 조회·발급하도록 한다.
- 다른 세션의 기존 인증 완료 상태에 영향을 주지 않는다.
- 재인증 절차에서 비밀번호 검증에 실패하면 기존 대기 상태를 복원하지 않는다.

### 11.3 성공 응답

- HTTP Status: 200 OK.
- Response DTO: AuthenticationStatusResponse.

```json
{
  "status": "MFA_PENDING"
}
```

세션 발급 및 저장과 필요한 상태 변경이 성공적으로 성립한 후 응답한다. Session ID와 만료 예정 시각은 §8.4의 계약에 따라 전달한다.

### 11.4 예외 처리

| 발생 조건 | HTTP Status / ErrorCode |
| --- | --- |
| 인증 완료 상태의 신규 인증 요청 | 409 / ALREADY\_AUTHENTICATED |
| 요청 형식·입력값 검증 실패 | 400 / BAD\_REQUEST |
| 미등록 Username·비활성 계정·비밀번호 자격 증명 누락·비밀번호 불일치 | 401 / INVALID\_CREDENTIALS |
| 계정 단위 실패 제한에 도달한 요청 | 401 / INVALID\_CREDENTIALS |
| 이미 일시 차단된 상태의 검증 요청 | 429 / AUTHENTICATION\_TEMPORARILY\_BLOCKED |
| 요청량 한도 초과 | 429 / AUTHENTICATION\_RATE\_LIMIT\_EXCEEDED |
| 비밀번호 검증 연산 동시성 제한 초과 | 503 / AUTHENTICATION\_BUSY |

CORS·CSRF 및 시스템 오류를 포함한 공통 예외와 복수 거부 조건의 우선순위는 §15를 따른다.

---

## 12. TOTP 검증

### POST /authentication/totp

### 12.1 요청 계약

Request DTO: TotpVerificationRequest.

```json
{
  "code": "012345"
}
```

TOTP 코드는 정확히 6자리 ASCII 숫자 문자열로 전달한다. 검증 규격은 §4.2를 따른다.

### 12.2 처리 규칙

- 유효한 TOTP 검증 대기 상태에서만 호출할 수 있다.
- 미인증 상태에서는 최초 인증을 요구한다. 인증 완료 상태에서는 신규 인증 요청을 거부하고 기존 상태를 유지한다.
- §4.6의 공통 검증 순서와 §4.4\~5의 인증 제한 정책을 적용한다.
- TOTP 자격 증명을 조회하여 Secret을 복호화하고 §4.2의 허용 Time Step 범위에서 코드를 검증한다.
- 정상 조회 결과 TOTP 자격 증명이 누락된 경우 401 / INVALID\_CREDENTIALS로 처리하고 계정 및 대기 세션 단위의 실패 횟수에 집계한다. 제한 도달 시 §4.4 및 §15.2의 응답 우선순위를 적용한다. 저장소 접근 장애 또는 복호화 실패는 시스템 오류로 구분하며 실패 횟수에 집계하지 않는다.
- 코드 일치 여부 및 Time Step 소비 가능 여부를 독립적으로 판단한다.
- §4.3에 따라 소비 대상을 결정하고 PostgreSQL의 조건부 UPDATE로 Time Step을 원자적으로 소비한다.
- 소비 트랜잭션이 커밋된 후에만 인증 완료 상태로 전이한다.
- 인증 완료 전환 시점에도 TOTP 검증 대기의 절대 유효기간을 충족해야 한다.
- 필수 인증 요소를 모두 충족한 상태를 구성하고 §5의 동시 세션 정책과 Session ID 갱신 규칙을 적용한다.
- 기존 CSRF Token을 무효화하고 인증 완료 세션에 900초 유휴 만료를 적용한다.
- 필요한 세션 전환 및 저장의 성공이 확인된 이후에만 인증 성공 응답을 제공한다.
- 일반 자격 증명 검증 실패는 §4.4의 계정 단위 및 세션 단위 제한을 적용한다. 재시도 허용 범위 내에서는 기존 대기 상태를 유지하며 유효기간을 연장하지 않는다.
- 세션 단위 실패 제한에 도달한 경우 해당 대기 세션을 폐기한다.

### 12.3 소비 커밋 후 전환 실패

- 소비된 Time Step은 되돌리지 않는다.
- 해당 인증 절차를 종료하고 대기 세션을 폐기한다. 동일 인증 절차의 재개를 허용하지 않는다.
- 클라이언트는 ID / Password 검증부터 새로운 유효 TOTP를 사용하여 다시 인증한다.
- 기존 인증 완료 세션의 처리 및 신규 세션 전환 실패의 정합성 계약은 §16을 따른다.
- Redis 장애 등 시스템 오류 응답만으로 소비·전환 여부를 구분할 수 없다면 클라이언트는 TOTP 재시도 전에 최초 인증 경로로 복귀한다.

### 12.4 성공 응답

- HTTP Status: 200 OK.
- Response DTO: AuthenticationStatusResponse.

```json
{
  "status": "AUTHENTICATED"
}
```

Session ID는 갱신된 Cookie로 전달하며 서버 기준 만료 예정 시각은 §8.4를 따른다.

### 12.5 예외 처리

| 발생 조건 | HTTP Status / ErrorCode |
| --- | --- |
| 미인증 또는 만료·철회된 대기 세션 | 401 / AUTHENTICATION\_REQUIRED |
| 인증 완료 상태의 신규 인증 요청 | 409 / ALREADY\_AUTHENTICATED |
| 요청 형식·입력값 검증 실패 | 400 / BAD\_REQUEST |
| TOTP 자격 증명 누락·코드 불일치·재사용 거부 | 401 / INVALID\_CREDENTIALS |
| 계정 단위 실패 제한 도달(세션 단위 제한 미도달) | 401 / INVALID\_CREDENTIALS |
| 세션 단위 실패 제한 도달 및 세션 폐기 | 401 / AUTHENTICATION\_RESTART\_REQUIRED |
| 이미 일시 차단된 상태의 검증 요청 | 429 / AUTHENTICATION\_TEMPORARILY\_BLOCKED |
| 요청량 한도 초과 | 429 / AUTHENTICATION\_RATE\_LIMIT\_EXCEEDED |
| Redis 장애 등 일시적 시스템 의존성 장애 | 503 / SERVICE\_UNAVAILABLE |

계정 단위 및 세션 단위 실패 제한에 동시에 도달한 경우 AUTHENTICATION\_RESTART\_REQUIRED 응답을 우선한다.

복호화·자격 증명 조회 오류, CORS·CSRF 및 기타 시스템 오류와 상세 거부 우선순위는 §15를 따른다. Time Step 소비 커밋 후 만료로 인한 거부에는 기존 만료 정책을 적용한다.

---

## 13. 인증 취소 및 로그아웃

### DELETE /authentication/session

### 13.1 상태별 처리 규칙

| 현재 상태 | 처리 |
| --- | --- |
| 미인증 | 접근 거부 |
| TOTP 검증 대기 | 현재 인증 절차 취소 및 세션 폐기 |
| 인증 완료 | 현재 세션 로그아웃 및 폐기 |

- 현재 요청의 유효한 인증 세션만 폐기한다.
- 미인증 상태의 CSRF Token 발급용 HTTP Session이 존재하더라도 호출을 허용하지 않는다.
- §5.4 및 §6.1에 따라 서버 세션을 무효화하고 해당 브라우저의 Cookie를 제거한다.
- 세션에 결부된 CSRF Token도 무효화한다.
- 서버 세션 폐기 이후에는 기존 Session ID로 인증 상태를 복원할 수 없다.
- 다른 인증 절차의 세션, 영속 자격 증명 및 TOTP 소비 상태를 변경하지 않는다.
- 계정 단위 인증 실패 횟수, 일시 차단 상태 및 Rate Limit 상태를 초기화하지 않는다.
- 운영자의 강제 세션 전량 철회와 구분한다.
- 폐기된 세션의 재사용 및 지연 저장에 의한 부활을 방지한다. 구현 정합성은 §16을 따른다.

### 13.2 HTTP 계약

- Request Body: 없음.
- 정상 응답: 204 No Content.
- Response Body: 없음.
- CSRF 검증을 적용한다.
- 서버 세션 폐기 성공 후 Cookie 삭제를 위한 Set-Cookie Header를 전달한다.

### 13.3 예외 처리

- 미인증 또는 만료·철회된 세션: 401 / AUTHENTICATION\_REQUIRED.
- CSRF 검증 실패: 403 / INVALID\_CSRF\_TOKEN.

선행 검증과 세션 폐기 과정의 시스템 오류는 §15\~16을 따른다.

---

## 14. 명시적 세션 연장

### POST /authentication/session/extend

### 14.1 처리 규칙

- 인증 완료 상태에서만 호출할 수 있다.
- 서버가 현재 세션의 유효성을 검증하고 §5.1의 900초 유휴 만료 정책에 따라 만료 시각을 갱신한다.
- 미인증 상태 및 TOTP 검증 대기 상태에서는 연장할 수 없다.
- 만료 또는 철회된 세션을 연장하거나 복원하지 않는다.
- Session ID와 인증 요소 및 CSRF Token을 유지한다.
- 자격 증명을 재검증하거나 새로운 인증 완료 세션을 생성하지 않는다.
- 사용자의 명시적인 연장 요청을 위한 API이며 자동 Keep-Alive 용도로 사용하지 않는다.
- 동시 만료 및 세션 폐기와 경합하는 경우에도 무효화된 세션이 다시 유효해지지 않아야 한다.
- 서버의 실제 갱신 성공을 확인한 이후에만 성공 응답을 제공한다.

### 14.2 HTTP 계약

- Request Body: 없음.
- 정상 응답: 204 No Content.
- Response Body: 없음.
- CSRF 검증을 적용한다.
- X-Session-Expires-At Header로 갱신된 만료 예정 시각을 전달한다.

### 14.3 예외 처리

| 발생 조건 | HTTP Status / ErrorCode |
| --- | --- |
| 미인증 또는 만료·철회된 세션 | 401 / AUTHENTICATION\_REQUIRED |
| TOTP 검증 대기 상태 | 403 / MFA\_REQUIRED |
| CSRF Token 누락 또는 불일치 | 403 / INVALID\_CSRF\_TOKEN |
| Redis 장애 등 일시적 시스템 의존성 장애 | 503 / SERVICE\_UNAVAILABLE |

복수 거부 조건의 우선순위 및 기타 시스템 오류는 §15\~16을 따른다.

---

## 15. 검증 및 예외 처리

### 15.1 공통 오류 응답

기존 `global.error`의 ErrorResponse 및 ErrorCode를 재사용한다. 인증 관련 오류는 Authentication API뿐 아니라 애플리케이션 전체의 공통 인증·접근 통제 계약으로 적용한다.

| HTTP Status | ErrorCode | 발생 조건 | 클라이언트 처리 |
| --- | --- | --- | --- |
| 400 Bad Request | BAD\_REQUEST | 요청 형식·입력값 검증 실패 | 입력값 확인 |
| 401 Unauthorized | INVALID\_CREDENTIALS | 비밀번호 또는 TOTP 검증 실패(재사용 거부 포함) | 현재 인증 요소 재입력 |
| 401 Unauthorized | AUTHENTICATION\_REQUIRED | 유효한 인증 세션 부재·만료·철회 | 최초 인증 |
| 401 Unauthorized | AUTHENTICATION\_RESTART\_REQUIRED | TOTP 세션 단위 실패 제한 도달 및 세션 폐기 | 제한 안내 후 최초 인증 |
| 403 Forbidden | MFA\_REQUIRED | TOTP 검증 대기 상태에서 인증 완료를 요구하는 리소스 접근 | TOTP 검증 화면 이동 |
| 403 Forbidden | INVALID\_CSRF\_TOKEN | CSRF Token 누락·불일치 | Token 재획득 및 실패 안내 |
| 403 Forbidden | FORBIDDEN | 허용되지 않은 CORS 요청 등 | 접근 거부 안내(응답 확인 가능 시) |
| 409 Conflict | ALREADY\_AUTHENTICATED | 인증 완료 상태에서 신규 인증 요청 | 기존 상태 확인 후 서비스 화면 이동 |
| 429 Too Many Requests | AUTHENTICATION\_TEMPORARILY\_BLOCKED | 인증 요소별 일시 차단 상태 | 일시 차단 안내 |
| 429 Too Many Requests | AUTHENTICATION\_RATE\_LIMIT\_EXCEEDED | 인증 요청 빈도 제한 초과 | 요청 빈도 제한 안내 |
| 503 Service Unavailable | AUTHENTICATION\_BUSY | 비밀번호 검증 연산 동시성 제한 초과 | 잠시 후 재시도 안내 |
| 503 Service Unavailable | SERVICE\_UNAVAILABLE | 일시적 시스템 의존성 장애 | 서비스 오류 안내 |
| 500 Internal Server Error | INTERNAL\_SERVER\_ERROR | 기타 예상하지 못한 시스템 오류 | 서비스 오류 안내 |

- 인증 고유 오류 9개를 기존 ErrorCode Enum에 추가한다. BAD\_REQUEST, FORBIDDEN 및 일반 시스템 오류는 기존 HttpStatus 기반 공통 오류 코드 생성 방식을 사용한다.
- 기존 ErrorResponse의 status, code, message, timestamp 구조를 변경하지 않는다.
- 메시지 문구 및 내부 예외 매핑은 구현 단계에서 결정하되 계정 열거 방지 원칙을 유지한다.
- 미등록 Username, 비활성 계정, 비밀번호 자격 증명 누락 및 비밀번호 불일치는 동일한 외부 오류(INVALID\_CREDENTIALS)로 처리한다. TOTP 자격 증명 누락도 코드 불일치·재사용 거부와 동일한 외부 인증 실패로 처리하며 §15.2의 제한 도달 계약을 적용한다.
- CORS에 의해 응답 읽기가 차단되는 경우 클라이언트가 오류 JSON을 읽을 수 있다고 가정하지 않는다.

비밀번호 검증 실패 응답 예시(메시지와 시각은 예시):

```json
{
  "status": 401,
  "code": "INVALID_CREDENTIALS",
  "message": "Authentication failed",
  "timestamp": "2026-12-29T17:00:00+09:00"
}
```

### 15.2 인증 실패 집계 및 제한 도달

- 실패 집계 대상 및 제외 조건은 §4.4를 따른다. 요청 형식·입력값 오류, 허용되지 않은 인증 상태, 시스템 오류, Rate Limit 및 Concurrency Limit 거부는 자격 증명 실패로 집계하지 않는다.
- 일반 자격 증명 검증 실패 및 계정 단위 실패 제한에 도달한 요청 자체는 401 / INVALID\_CREDENTIALS를 반환한다.
- 이미 일시 차단된 상태의 후속 요청은 429 / AUTHENTICATION\_TEMPORARILY\_BLOCKED를 반환한다.
- TOTP 검증 대기 세션의 5회 실패 제한 도달 시 해당 세션을 폐기하고 401 / AUTHENTICATION\_RESTART\_REQUIRED를 반환한다.
- 계정 단위 및 세션 단위 실패 제한에 동시에 도달하면 AUTHENTICATION\_RESTART\_REQUIRED를 우선 반환하며 계정 단위 차단 상태도 정상 반영한다.
- CSRF 검증 실패 요청은 자동 재전송하지 않는다. 필요한 경우 인증 상태 조회 및 Token 재획득을 수행한다.

### 15.3 복수 요청 거부 조건의 공통 우선순위

| 순서 | 검증 또는 처리 | 거부 응답 |
| --- | --- | --- |
| 1 | CORS | 403 / FORBIDDEN |
| 2 | Rate Limit (인증 요소 검증 Endpoint) | 429 / AUTHENTICATION\_RATE\_LIMIT\_EXCEEDED |
| 3 | CSRF (보호 Method) | 403 / INVALID\_CSRF\_TOKEN |
| 4 | 인증 상태 및 접근 조건 | 상태별 401 / 403 / 409 |
| 5 | 요청 형식 및 입력값 | 400 / BAD\_REQUEST |
| 6 | 인증 요소별 일시 차단 상태 | 429 / AUTHENTICATION\_TEMPORARILY\_BLOCKED |
| 7 | 비밀번호 검증 연산 동시성 제한 | 503 / AUTHENTICATION\_BUSY |
| 8 | 자격 증명 검증 및 결과 반영 | 기존 성공·실패 및 제한 도달 계약 |

- 해당 Endpoint에 적용되는 단계만 수행한다. 최초 거부 조건의 응답을 반환하고 후속 검증 및 비즈니스 처리를 실행하지 않는다.
- 유효한 CORS Preflight는 1단계에서 정상 종료한다.
- Rate Limit의 집계 범위는 §4.5를 따른다. 인증 실패 집계 및 제한 동시 도달 시 응답은 §15.2를 따른다.
- 인증 상태의 접근 조건 검증과 실제 인증 상태 변경을 구분한다. 접근 조건에 통과했다는 사실만으로 후속 인증 절차를 성공 처리하지 않는다.
- 위 순서는 외부 동작 계약이다. 특정 필터의 구현 또는 등록 순서를 강제하지 않는다.
- 저장소 장애는 공통 시스템 오류 계약을 적용한다.

### 15.4 WWW-Authenticate Header

모든 401 Unauthorized 응답에 다음 Header를 포함한다.

```javascript
WWW-Authenticate: Session realm="Grimault"
```

- Session은 기존 Cookie 기반 인증 방식을 나타내는 프로젝트 고유의 비표준 Authentication Scheme이다.
- RFC 9110 §11.6.1의 401 응답 Challenge 요구사항을 충족하기 위한 계약이다. 범용 클라이언트의 자동 인증 상호운용성을 보장하지 않는다.
- 기존 인증 API와 Cookie 전달 계약을 유지한다. Authorization Header 기반 인증 증표 전달을 추가하지 않는다.
- 프론트엔드에 별도의 Challenge Header 해석 또는 인증 처리 변경을 요구하지 않는다.
- 보안 필터와 MVC 예외 처리 경로 모두 동일하게 적용한다.

### 15.5 시스템 오류 및 실패 경계

- Redis 및 PostgreSQL 접근 장애, 자격 증명 조회·복호화·검증 과정의 내부 오류, 세션 저장·갱신·폐기 오류 및 기타 예상하지 못한 내부 오류를 자격 증명 검증 실패와 구분한다.
- 일시적 시스템 의존성 장애에는 503 / SERVICE\_UNAVAILABLE, 기타 예상하지 못한 내부 오류에는 500 / INTERNAL\_SERVER\_ERROR를 적용한다.
- TOTP Time Step 소비 커밋 후 인증 완료 전환 실패 시 해당 인증 절차를 종료하고 최초 인증부터 다시 수행하도록 한다. Redis 장애는 503 / SERVICE\_UNAVAILABLE로 처리하며 자격 증명 실패로 집계하지 않는다.
- TOTP 요청의 시스템 오류 응답만으로 소비·전환 여부를 확인할 수 없는 경우 재시도 전에 최초 인증 경로로 복귀한다. 만료로 인한 거부에는 기존 만료 계약을 적용한다.
- 금융 데이터 커밋 후 Redis 유휴 만료 갱신에만 실패한 경우 기존 정상 성공 응답을 유지하고 X-Session-Expires-At Header를 생략한다. 상세 계약은 §16.6을 따른다.
- Spring Security 내부 예외와 공통 ErrorResponse 간 매핑 및 추가 세부 ErrorCode의 필요성은 구현 단계에서 검토한다.
- 추가 ErrorCode가 클라이언트의 새로운 인증 상태 전이 또는 별도의 후속 동작을 요구하는 경우 본 명세에 해당 계약을 반영한다.

---

## 16. 공통 구현 계약

### 16.1 패키지 및 Spring Security 구성

기존 [백엔드 패키지 전략](https://github.com/blue1769/grimault/blob/main/docs/backend-package-strategy.md)의 Package by Feature / Domain 및 단방향 의존성 원칙을 유지한다.

- `com.blustar.grimault.domain.authentication`을 독립 도메인으로 구성한다.
- 기존 도메인 하위 구조(controller, dto, entity, repository, service)를 필요한 범위에서 활용한다.
- 인증 정책에 의존하는 Spring Security 설정 및 인증 전용 구성 요소는 인증 도메인 내부(config, security 등)에 응집시킨다. 세부 클래스 및 하위 패키지 명칭은 구현 시 책임에 따라 결정한다.
- 기존 global.error의 공통 ErrorResponse 및 ErrorCode를 재사용한다. global에서 인증 도메인을 직접 역참조하지 않으며 금융 도메인에 인증 상태 및 자격 증명 모델 의존성을 추가하지 않는다.
- 단일 SecurityFilterChain을 구성한다.
- 공개 대상 및 인증 절차에 필요한 접근 예외는 HTTP Method / URI별로 명시한다. 그 외 요청의 기본 접근 조건은 유효한 MFA 완료 상태로 한다.
- 신규 금융 API에도 별도의 개별 인증 설정 없이 기본 보호 정책을 적용한다. 운영·관리용 리소스의 외부 비공개 원칙을 유지한다.
- 표준 CORS, CSRF, SecurityContext 및 Spring Session Redis 연동 기능을 활용한다.
- 자체 JSON 인증 API를 제공하므로 기본 Form Login, HTTP Basic, OTT Login, Remember Me 등을 사용하지 않는다.

### 16.2 인증 객체·Filter·Service 책임 경계

#### 인증 객체

- SecurityContext는 Authentication을 보관한다. Principal에는 사용자 UUID 등 필요한 식별 정보만 표현한다.
- 검증된 인증 요소는 FactorGrantedAuthority의 PASSWORD 및 별도 TOTP Authority(명칭 예: FACTOR\_TOTP)와 각각의 issuedAt으로 표현한다. TOTP와 OTT를 구분한다.
- 원본 비밀번호, 비밀번호 해시, TOTP Secret 및 제출된 코드를 검증 이후 SecurityContext나 세션에 보관하지 않는다.
- 논리적 인증 상태는 유효한 인증 객체의 필수 요소 충족 여부에서 도출한다. 중복 상태값이나 별도 상태 전이 엔진을 추가하지 않는다.

#### 처리 책임

| 논리적 책임 | 처리 범위 |
| --- | --- |
| 인증 절차 조율 | 상태 판단, 요소 검증 요청, 결과 반영 및 상태 전이 |
| 비밀번호 검증 | 계정 조회, Argon2id 및 Dummy Hash 검증 |
| TOTP 검증 | Secret 복호화, 코드 확인, Time Step 소비 |
| 세션 관리 | 생성·갱신·만료·폐기 및 동시 세션 통제 |
| 인증 시도 통제 | 실패 집계·차단, 요청 빈도 및 연산 동시성 제한 |

- Filter는 CORS·CSRF, SecurityContext 복원, 세션 유효성 및 공통 접근 통제를 담당한다.
- 인증 API는 REST Controller로 구현하여 기존 Spring MVC DTO/Validation 및 응답 계약을 활용한다. 인증 요청 처리 자체를 별도의 인증 전용 Filter로 구현하지 않는다.
- AuthenticationManager / AuthenticationProvider는 개별 인증 요소 검증에 활용하며 전체 순차 인증 및 상태 전이는 인증 도메인의 애플리케이션 Service가 명시적으로 조율한다.
- Controller 기반 인증 처리에서 SecurityContextRepository 저장 및 SessionAuthenticationStrategy 등 표준 기능을 명시적으로 연동한다.
- 비밀번호 및 TOTP 검증 성공 시 Session ID 갱신, CSRF Token 초기화 및 필요한 인증 상태 저장을 수행한다. 프레임워크가 이를 자동으로 수행한다고 가정하지 않는다.
- 클래스 및 인터페이스의 개수와 구체적인 구조는 구현 시 책임에 따라 결정한다.

### 16.3 TOTP 계산 및 소비 트랜잭션

#### 표준 계산

- RFC 4226/6238 알고리즘 계산을 전용 라이브러리에 위임한다.
- [java-otp](https://github.com/jchambers/java-otp)를 채택 방향으로 하며 최종 버전 및 소스·보안 이력은 구현 시 검토한다.
- Grimault는 Secret 복호화, 고정 파라미터 및 입력값 검증, 허용 후보 Time Step 산출, 코드 일치 판단, 재사용 방지 및 실패 제한을 담당한다.
- 복수 후보에 일치하면 §4.3에 따라 가장 큰 Time Step을 단일 소비 대상으로 선택한다.
- RFC 6238 공식 Test Vector(8자리 설정)와 프로젝트의 실제 6자리 코드 및 선행 0 보존을 별도로 검증한다.

#### Time Step 소비

- §4.3의 조건부 UPDATE를 기존 HQL 우선 원칙에 따라 HQL 및 @Modifying으로 구현하는 것을 우선한다.
- 단일 갱신 건수로 소비 여부를 판단하며 별도 락이나 소비 이력 테이블을 추가하지 않는다.
- 갱신 1건 및 해당 PostgreSQL 트랜잭션 커밋 이후에만 Redis 인증 완료 상태 전이를 시도한다.
- 갱신 0건 또는 DB 커밋 실패 시 인증 완료로 전이하지 않는다.
- HQL Bulk Update에 따른 영속성 컨텍스트 일관성을 구현 시 확인한다.
- 자격 증명 변경과 소비 간 경합은 백엔드 중지 상태의 운영 절차로 통제한다.

### 16.4 세션 전이 정합성 및 동시성

#### 저장소 간 처리 순서

PostgreSQL과 Redis를 분산 트랜잭션으로 묶지 않는다.

- Time Step 소비 커밋 후 만료나 Redis 장애로 인증 완료 전환에 실패해도 소비된 Time Step을 되돌리지 않는다.
- 해당 MFA\_PENDING 세션을 폐기하고 동일 인증 절차의 재개를 허용하지 않는다. ID / Password 검증부터 새로운 유효 TOTP로 재인증한다.
- 기존 인증 완료 세션이 아직 폐기되지 않았다면 기존 유효 상태를 유지한다.
- 기존 완료 세션 폐기 후 신규 완료 세션 저장에 실패한 경우 기존 세션을 복원하지 않는다.
- 신규 인증 완료 상태의 성립을 확인하지 못한 경우 성공으로 응답하거나 인증 완료 증표를 발급하지 않는다.
- Redis 장애로 폐기·저장 결과를 확인할 수 없는 경우 물리적으로 폐기 또는 저장이 완료되었다고 가정하지 않는다. 실패한 인증 절차의 재사용 및 무효화된 세션의 부활을 방지한다.
- 성공 응답은 세션 전환 및 필요한 상태 저장이 성공했음을 확인한 이후에만 제공한다.

#### 동시 세션 제어

- 계정당 인증 완료 세션 최대 1개 불변 조건을 위해 초기 단일 JVM에서 인증 상태 전이를 직렬화한다.
- 임계 구역 진입 후 Redis의 최신 세션 상태를 확인한다. 기존 완료 세션 폐기와 신규 완료 세션 저장까지 잠금 범위에 포함한다.
- 만료, 인증 취소, 로그아웃 및 다른 인증 완료 요청과의 경합을 고려한다.
- 일반 금융 요청 전체를 직렬화하지 않는다.
- 요청 종료 시점의 Spring Session 저장, 폐기된 세션의 지연 저장 및 Redis 연결 복구 시 명령 재전송 등으로 무효화된 세션이 다시 유효해지지 않아야 한다.
- 표준 프레임워크 기능을 우선 활용하되 불변 조건이 자동으로 보장된다고 가정하지 않는다. 부족한 부분은 구현 단계에서 보완한다.
- 위 계약은 실제 Redis 및 PostgreSQL을 연동한 동시성·장애 검증으로 확인한다. 세부 검증 범위는 §17을 따른다.
- 자격 증명 변경 및 운영자 강제 철회는 백엔드 중지 상태에서 수행하여 신규 인증과의 경합을 제거한다.

#### 인증 상태 저장소

- §3.1의 Grimault 전용 비영속 Redis 구성을 적용한다.
- 인증 세션과 인증 제한 상태의 Key 범위를 분리한다. 세션 전량 폐기와 인증 제한 초기화를 구분한다.
- Spring Session 저장·직렬화 구성, Redis Key 범위, 제한 상태의 원자적 갱신, 잠금 범위, 최신 세션 재조회 및 저장 완료 시점은 위 계약을 충족하는 범위에서 구현 시 결정한다.

| 저장소 전제 | 요구사항 |
| --- | --- |
| RDB / AOF 영속화 | 모두 비활성화 |
| Eviction Policy | noeviction |
| Redis 데이터 백업 및 복원 | 미지원 |
| 데이터 만료 | 항목별 확정 TTL 적용 |
| 메모리 한도 | 구현·배포 시 측정 및 결정 |
| 네트워크 | 격리된 내부 통신, 외부 포트 미공개 |

| 상황 | 인증 세션 | 인증 제한 상태 |
| --- | --- | --- |
| Redis 접근 장애 | 인증 및 보호 리소스 접근 차단 | 인증 시도 차단 |
| 동일 Redis의 일시적 연결 장애 후 정상화 | 기존 유효 상태 유지 | 기존 유효 상태 유지 |
| Redis 재시작 | 전량 소실 | 초기화 |
| 백엔드만 재시작 | 기존 유효 상태 유지 | 기존 유효 상태 유지 |
| 운영자 강제 철회 | 전량 폐기 | 유지 |

- 이전 RDB/AOF 파일을 복원하지 않는다. Redis 재시작 이후 기존 세션의 복원 및 재사용을 허용하지 않는다.
- 임의 Eviction으로 인증 세션이나 인증 제한 상태가 소실되지 않도록 한다. 접근 허용 및 인증 상태 전이에 필요한 Redis 조회·저장·갱신 실패는 Fail Closed 및 §15의 시스템 오류 계약을 적용한다.
- 금융 트랜잭션 커밋 이후 유휴 만료 갱신에만 실패한 경우 §16.6을 적용한다.
- 일시적 연결 장애 복구 시에도 만료·철회된 상태가 지연 저장이나 명령 재전송으로 다시 유효해지지 않아야 한다.
- Redis 장애·재시작 및 동시 요청 상황의 세션 부활 방지와 실제 메모리 한도는 구현·검증 시 확인한다.

### 16.5 공통 오류 처리 및 금융 API 통합

#### 보안 계층과 MVC 계층

- 기존 global.error의 ErrorResponse, 팩토리 메서드 및 ErrorCode를 공통 계약으로 재사용한다.
- 보안 필터의 인증·접근 통제 오류는 AuthenticationEntryPoint, AccessDeniedHandler 등 Spring Security의 표준 확장점을 활용한다.
- 미인증 접근, MFA 미충족, CSRF 검증 실패 및 기타 접근 거부를 §15에서 확정한 HTTP Status 및 ErrorCode에 명시적으로 매핑한다. 프레임워크의 기본 MFA 오류 처리 동작을 그대로 가정하지 않는다.
- Controller / Service에서 발생하는 인증 요소 검증 실패 및 정책 위반은 기존 GrimaultException / GlobalExceptionHandler 등 MVC 예외 처리 체계를 활용한다.
- 두 처리 경로 모두 모든 401 응답에 §15.4의 WWW-Authenticate Header를 포함한다.
- CORS 및 저장소 장애 등 별도 처리 경계에서도 §15의 공통 오류 계약을 적용한다.
- 보안 오류 처리 구현은 인증 도메인 내부에 응집시킨다. GlobalExceptionHandler를 Spring Security에 종속시키거나 보안 필터의 예외를 MVC 계층으로 강제 전달하지 않는다.
- 공통 응답 계약은 공유하되 오류 처리 책임 자체를 하나의 구현체로 강제 통합하지 않는다.

#### 기존 금융 API 통합

- 금융 API는 기본적으로 유효한 MFA 완료 상태를 요구한다.
- 개별 금융 Controller에 인증 관련 Annotation이나 상태 검증 로직을 추가하지 않는다.
- 기존 금융 Controller, Service, Repository, Entity 및 DTO를 변경할 필요가 없도록 구성한다. 사용자 식별자 및 금융 데이터 소유 관계를 추가하지 않는다.
- 금융 API의 비즈니스 로직, 정상 응답 및 기존 비즈니스 오류 계약을 유지한다.
- 공통 인증·인가, CSRF·CORS 처리 및 세션 만료 예정 시각 Header는 §6의 공통 HTTP 보안 계약을 적용한다.

### 16.6 금융 트랜잭션 커밋 후 Redis 세션 갱신 실패

인증·인가 판단, 금융 비즈니스 처리 결과 및 후속 세션 유휴 만료 갱신을 구분한다.

- 인증 상태를 확인할 수 없거나 인가 조건이 충족되지 않으면 금융 비즈니스 로직 실행 전에 Fail Closed 및 §15의 오류 응답을 적용한다.
- 금융 트랜잭션 커밋이 성공하고 이후 Redis 세션 유휴 만료 갱신에만 실패한 경우 기존 정상 HTTP Status(2xx) 및 Response Body를 유지한다.
- 실제 갱신된 만료 시각을 보장할 수 없으므로 X-Session-Expires-At Header를 생략하고 서버 오류 로그를 기록한다.
- 커밋된 금융 데이터를 되돌리거나 해당 거래를 실패로 처리하지 않는다.
- 유휴 만료 갱신 실패 자체를 기존 세션의 무효화로 간주하지 않는다.

후속 금융 API 요청은 독립적으로 접근 조건을 검증한다.

| 후속 요청의 상태 | 처리 |
| --- | --- |
| Redis 장애 지속으로 인증 상태 확인 불가 | 503 / SERVICE\_UNAVAILABLE |
| Redis 정상화 후 유효한 인증 세션 부재 | 401 / AUTHENTICATION\_REQUIRED |
| 기존 인증 완료 세션이 여전히 유효함 | 정상 접근 허용 |

- 클라이언트는 세션 갱신 실패만을 이유로 성공한 금융 요청을 재전송하지 않는다.
- 네트워크 단절 등 금융 거래 처리 결과 자체가 불확실한 상황의 일반적인 중복 요청 방지 정책은 별개 검토 범위다. 본 인증 구현에서 Idempotency Key를 신규 도입하지 않는다.

---

### 16.7 보안 로그 및 세션 추적

기존 SLF4J / Logback 체계를 활용하고 구조화된 보안 로그(JSON)를 일반 애플리케이션 로그와 구분하여 로컬에 기록한다.

| 분류 | 기록 대상 |
| --- | --- |
| 비밀번호·TOTP 검증 | 각 요소 성공·실패, TOTP 재사용 거부 |
| 접근 통제 | 인증 상태에 따른 접근 거부, CSRF 검증 실패, CORS 거부 |
| 인증 제한 | 일시 차단, 요청 빈도·연산 동시성 제한 |
| 인증 관련 시스템 오류 | 자격 증명 복호화, 세션 저장·조회·갱신 등 내부 오류 |
| 세션 생성·전이 | TOTP 검증 대기, 인증 완료, Session ID 갱신 |
| 세션 갱신 | 명시적 세션 연장 |
| 세션 종료 | 로그아웃, 인증 취소, 관측 가능한 만료 확인 |
| 세션 철회 | 신규 인증에 따른 기존 세션 폐기 (운영자 강제 철회 이력은 별도 운영 절차에서 기록) |
| 금융 API 접근 | 요청 시각, HTTP Method, URI, HTTP Status, 추적용 세션 식별자, Client IP |

- 인증·보안 이벤트에는 시각, 이벤트 종류, 성공·실패 또는 오류 코드, 관련 사용자 및 추적용 세션 식별자 등 해당 시점에서 확인 가능한 정보를 기록한다.
- 인증 세션 생성 이전의 요청에 추적용 세션 식별자가 반드시 존재할 필요는 없다.
- 일반 금융 요청에 수반되는 통상적인 유휴 만료 갱신은 별도 이벤트로 기록하지 않는다.
- 원본 Session ID, 원본 자격 증명, 요청·응답 Body, 민감한 Header 및 Parameter는 기록하지 않는다.
- 금융 도메인의 변경 전후 값, 변경 사유 및 도메인 객체별 Activity Log는 초기 범위에 포함하지 않는다.

#### 추적용 세션 식별자

- 비밀번호 검증 성공 시 별도의 추적용 UUID를 생성하고 Redis Session 속성으로 저장한다.
- 동일 인증 절차의 Session ID 갱신 및 MFA 완료 이후에도 해당 UUID를 유지한다. 세션 폐기 시 생명주기가 종료된다.
- 최초 인증 재요청으로 새 인증 절차를 시작하면 별도의 추적용 UUID를 생성한다.
- 로그 상호 연관 및 운영자의 현존 세션 대응 확인에만 사용한다.
- 클라이언트에 전달하지 않으며 인증·인가 판단이나 Session ID 대신 사용하지 않는다.
- Redis Session Key를 대체하거나 별도의 역방향 인덱스를 구축하지 않는다.

로컬 보안 로그는 외부 로그 수집·관측 도구 도입 여부와 무관하게 유지한다. 관측 도구 연동 성공은 인증 구현 및 배포 완료의 필수 조건이 아니며 애플리케이션에 이메일 발송, 실시간 탐지·자동 철회 및 외부 증적 보관 기능을 추가하지 않는다.

---

## 17. 구현 및 검증 기준

기존 프로젝트의 테스트 명세 관리 및 검증 전략을 유지한다. 실제 저장소나 HTTP 보안 경계의 동작이 정합성의 전제인 규칙은 Mock 기반 단위 테스트만으로 검증 완료 처리하지 않는다.

### 17.1 검증 수단별 책임

| 검증 수단 | 검증 책임 |
| --- | --- |
| Postman | 실제 HTTP 요청·응답, 인증 API 계약 및 테스트 저장소 연동 |
| 단위 테스트 | 인증 정책, 조건 분기, 상태 판단, 계산 및 경계값 |
| 자동화 통합 테스트 | Spring Security 연동, PostgreSQL / Redis 원자성·동시성·장애 및 세션 정합성 |
| 브라우저 검증 | Cookie 전송 정책, 실제 CORS 집행, 프론트엔드 인증 상태·CSRF 연동 |
| 운영 환경 검증 | 배포 구성, 장애·재시작 복구 및 운영자 관리 절차 |

구체적인 테스트 시나리오는 기존 프로젝트의 test-specifications/ 관리 방식에 따라 회귀 위험도, 도메인 정합성 및 조건 분기 복잡성을 기준으로 선정·명세화한다.

### 17.2 Postman 실제 HTTP 검증

- 인증 API 6개 Endpoint의 대표 정상·실패 응답, 상태별 허용·거부 및 공통 ErrorResponse / ErrorCode / WWW-Authenticate 계약.
- Cookie 발급·갱신·삭제 속성 및 이전 Session ID 무효화.
- CSRF Token 조회·재획득 및 누락·불일치 거부.
- 인증 상태 조회·전이, TOTP 검증 대기 절대 만료, 인증 완료 유휴 만료 및 명시적 연장.
- X-Session-Expires-At Header 전달 및 갱신.
- 복수 클라이언트에서 TOTP 검증 대기와 신규 MFA 완료에 따른 기존 세션 교체·무효화.
- 대표 금융 API의 조회·등록·수정·삭제에 대한 인증 상태별 접근 통제 및 CSRF 적용, 인증 완료 이후 기존 정상·오류 응답 동작.
- CORS 요청 및 Preflight의 서버 응답 계약.

정책의 모든 경계값 및 조합별 예외 조건을 Postman으로 반복하지 않는다. 해당 조건은 자동화 테스트에서 검증하고 실제 브라우저의 Cookie 및 CORS 집행은 브라우저 검증으로 확인한다.

### 17.3 자동화 테스트 검증 범위

| 검증 영역 | 핵심 시나리오 |
| --- | --- |
| 인증 상태 모델 | 상태별 Behavior 허용·거부, 전이·재요청, 만료 경계 |
| 비밀번호 검증 | 입력 형식 및 NFC 정규화, Argon2id, Dummy Hash, 계정 열거 방지, 자격 증명 실패·시스템 오류 구분 |
| TOTP 검증 | RFC 6238 공식 Test Vector, 실제 6자리 및 선행 0, 허용 Time Step, 복수 일치 시 최대값 선택, 재사용 방지 |
| 인증 실패 통제 | 요소별·계정별·세션별 집계, 제한 도달·차단·해제·초기화, 실패 집계 제외 조건 및 동시 요청 |
| 요청량·연산 통제 | IP별·전체 Fixed Window Rate Limit, Semaphore 동시성 제한 및 예외 시 Permit 반환 |
| 세션 생명주기 | 절대·유휴 만료, 연장, 식별자 갱신, 폐기·철회, 동시 세션 최대 1개 불변 조건 |
| HTTP 보안 | 접근 통제, CSRF 및 CORS, 복수 거부 조건 우선순위, Rate Limit 집계 범위, 공통 오류 및 Header |
| 저장소 정합성 | 조건부 UPDATE·커밋 순서, 실제 Redis TTL·원자적 갱신, 동시 전이·지연 저장·재전송, 장애·재시작, 세션 전환 실패, 금융 커밋 이후 세션 갱신 실패 |

- RFC 공식 Test Vector는 규격의 8자리 설정을 사용하고 프로젝트의 6자리 코드 정책을 별도로 검증한다.
- 테스트 인프라 및 테스트 코드의 구체적인 구성은 구현 단계에서 결정한다.

### 17.4 실제 저장소 및 HTTP 경계의 필수 검증

격리된 테스트 환경에서 실제 PostgreSQL과 Redis를 연동한다.

#### TOTP 소비 및 세션 전환

- 조건부 UPDATE의 원자성 및 동시 소비 방지.
- 소비 트랜잭션 커밋 이후에만 인증 완료 전이를 허용하는지 확인.
- Time Step 소비 커밋 후 세션 전환 실패 시 소비 상태 유지, MFA\_PENDING 재사용 불허 및 인증 성공 응답 미제공.
- 기존 인증 완료 세션 폐기 전 실패와 폐기 후 신규 저장 실패의 처리 차이.
- 동시 인증 완료, 만료, 인증 취소 및 로그아웃 경합에서 최대 1개 인증 완료 세션 불변 조건 유지.
- Redis 실제 TTL, 제한 상태의 원자적 갱신 및 동시 요청에 의한 제한 우회 방지.
- 요청 종료 시점의 세션 저장, 지연 저장 및 Redis 연결 복구 시 명령 재전송에 의한 무효화 세션 부활 방지.
- Redis 재시작, 백엔드 재시작 및 일시적 연결 장애 복구의 상태 유지·폐기 정책.

#### 금융 트랜잭션과 세션 갱신의 실패 경계

실제 HTTP 경계에서 금융 트랜잭션 커밋 이후 Redis 유휴 만료 갱신만 실패하는 상황을 검증한다.

- 기존 정상 HTTP Status 및 Response Body 유지.
- X-Session-Expires-At Header 생략.
- 금융 데이터 단일 커밋 확인.
- 요청 종료 시점의 Spring Session 저장 실패가 정상 금융 응답을 오류 응답으로 변환하지 않는지 확인.
- 후속 요청의 Redis 상태 및 세션 유효성에 따른 503 / 401 / 정상 처리 분기.

#### 복수 거부 조건 및 집계 범위

- 복수 거부 조건을 동시에 만족하는 요청의 최초 거부 응답 및 후속 검증·비즈니스 처리 미실행.
- CORS 거부 및 유효한 Preflight의 Rate Limit 집계 제외.
- CSRF 실패, 상태 거부, 입력 오류, 차단 및 연산 제한 거부 요청의 Rate Limit 집계 포함.
- Rate Limit 집계와 자격 증명 실패 집계의 독립성.
- 계정 단위 및 TOTP 세션 단위 제한 동시 도달 시 응답 우선순위 및 두 제한 상태의 반영.

### 17.5 구현 시 확정 및 검증할 기술 항목

- 실제 배포 환경에서 Argon2id 검증 시간과 동시 실행 부하 측정.
- TOTP 라이브러리의 최종 버전, 소스 및 보안 이력 검토.
- Spring Session 저장·직렬화 및 SecurityContextRepository / SessionAuthenticationStrategy 연동.
- Redis Key 범위, TTL, 메모리 한도 및 제한 상태의 원자적 갱신 구현.
- 인증 상태 전이 잠금 범위, 최신 세션 재조회 및 세션 저장 완료 시점.
- 표준 프레임워크 동작만으로 충족되지 않는 정합성 요구사항의 보완.
- 공통 ErrorResponse와 보안 계층·MVC 계층의 오류 매핑.
- 보안 로그 구조 및 민감 정보 미기록 정책.
- 위 항목의 구체적인 구현 선택은 본 명세의 외부 계약 및 불변 조건을 충족하는 범위에서 확정한다.

### 17.6 기존 금융 API 회귀 검증

- 인증 구현·검증 단계에서 기존 전체 자동화 테스트를 수행한다.
- 대표 금융 API의 실제 HTTP 인증 연동 및 기존 정상·오류 응답을 Postman으로 검증한다.
- 전체 금융 API의 HTTP 수준 회귀 검증은 이후 프론트엔드 구현과 연계하여 실제 서비스 사용 흐름에서 수행한다.
- 프론트엔드 개발 과정에서 검증되지 않는 API 및 조건은 별도로 검증한다.
- 인증 도입만을 이유로 기존 금융 API 전체의 수동 검증을 중복 수행하지 않는다.

### 17.7 환경별 검증 및 운영 전환

| 시점 | 수행 범위 |
| --- | --- |
| 인증 구현·검증 | Test DB에 인증 Schema 구성, 테스트용 전용 Redis 연동, Postman 및 자동화 검증 |
| 인증 구현·검증 완료 직후 | Production DB 인증 Schema 반영, Production용 전용 Redis 등 운영 인프라 사전 준비 |
| 배포 및 프론트엔드 구현·검증 | 배포된 API는 Test DB 및 테스트용 Redis에 연결하여 실제 클라이언트 연동·회귀 검증 |
| 전체 서비스 구현·검증 완료 이후 | Production 환경 전환 및 실제 운영 접근 통제 확인 |

- 개발·검증 환경에서 Production DB 및 Production용 Redis에 연결하지 않는다.
- 운영 인프라 사전 준비와 실제 운영 환경 전환을 분리한다.
- 실제 브라우저의 Cookie 전송, CORS 집행, CSRF 및 인증 상태 연동을 프론트엔드 검증 과정에서 확인한다.
- Production 자격 증명 등록 및 환경별 설정은 본 명세의 자격 증명·저장소 계약을 준수하여 실제 운영 전환 전에 완료한다. 최초 등록 완료 여부는 실제 MFA 성공으로 확인한다.
- 구체적인 운영 환경 설정, 배포 절차 및 운영 도구는 별도 운영 프로젝트에서 관리한다.
