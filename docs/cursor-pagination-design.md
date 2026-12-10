# Keyset Pagination 설계 및 구현

- [사용 가이드](cursor-pagination-usage.md)

## 개발 목적 및 추상화 범위

### 개발 목적

Spring MVC API를 위한 도메인 및 데이터 접근 기술 독립적인 Keyset Pagination 공통 모듈을 구현한다.

### 추상화 범위

#### 페이지네이션 핵심 기능

- 기본 및 최대 페이지 크기 등 페이지네이션 정책 관리
- 페이지 탐색 위치의 표현
- 탐색 위치 정보의 직렬화, 역직렬화 및 유효성 검증
- 조회 결과를 기반으로 한 페이지 구성
- 다음 페이지 존재 여부 판단 및 탐색 위치 생성
- 페이지네이션 정보를 유지하는 콘텐츠 변환

#### HTTP 연동 기능

- 페이지네이션 요청 파라미터 해석
- 기존 조회 조건을 유지하는 다음 페이지 요청 URI 구성
- 페이지네이션 메타데이터의 HTTP 응답 헤더 변환
- 페이지 콘텐츠의 HTTP 응답 본문 반환

### 추상화 범위에서 제외하는 사항

- 도메인별 정렬 기준 및 탐색 위치 구성 속성의 정의
- 도메인별 탐색 위치 값의 유효성 검증
- 실제 데이터 조회 및 Keyset 조회 조건의 구성
- 개별 엔드포인트의 HTTP 응답 계약 및 전체 HTTP 처리 흐름의 정합성 보장

### 설계 원칙

- 페이지네이션 핵심 기능은 HTTP 및 데이터 접근 기술에 의존하지 않는다.
- 공통 책임과 도메인 고유 책임을 분리한다.
- 각 구성 요소는 독립적으로 검증할 수 있도록 설계한다.
- 실행 의도의 명시성과 타입 안전성을 고려한다.

## Cursor 모델

### 책임 정의

Cursor는 정렬된 데이터 집합에서 탐색을 재개할 기준 위치를 표현한다.

### 설계 결정

- 공통 Cursor 모델은 Marker Interface로 정의한다.
- 구체적인 탐색 기준 속성과 자료형은 각 도메인에서 정의한다.
- Cursor 구현체는 불변 객체로 구성한다.
- 요청 모델은 Generic을 활용하여 구체적인 Cursor 타입을 보존한다.
- 페이지 크기, 정렬 방향 및 직렬화는 Cursor의 책임에 포함하지 않는다.
- 정렬 기준과 Cursor 구성 속성은 탐색 위치의 유일성을 보장해야 한다.
- Cursor 구현체 자체는 Generic 타입 파라미터를 선언하지 않는다.

### 설계 근거

- 도메인별 탐색 기준을 명시적인 데이터 구조로 표현한다.
- 컴파일 타임 타입 안전성을 확보한다.
- 탐색 위치의 표현과 페이지네이션 정책 및 처리 로직을 분리한다.
- 필요한 책임만을 추상화하여 모델의 구조적 단순성을 유지한다.

## Cursor Codec

### 책임 정의

Cursor 객체와 외부 전달용 토큰 문자열 간의 양방향 변환을 책임진다.

### 설계 결정

- `encode()`: Cursor 객체를 토큰 문자열로 변환한다.
- `decode()`: 토큰 문자열을 구체적인 Cursor 객체로 복원한다.
- JSON 직렬화, UTF-8 및 Base64URL without Padding 인코딩을 사용한다.
- 역직렬화 대상 타입은 호출자가 지정한다.
- 변환 형식 및 구조의 유효성을 검증하며, 변환 실패 시 명시적인 예외를 발생시킨다.
- 내부 상태를 관리하지 않는다.
- HTTP 전달 방식 및 도메인별 유효성 검증에 관여하지 않는다.
- 디코딩 시에도 UTF-8 및 Base64URL without Padding 형식을 엄격하게 적용한다.
- 정규 Base64URL 인코딩 형식에 부합하지 않는 토큰은 허용하지 않는다.

## CursorSlice 모델

### 책임 정의

페이지네이션 결과로서 현재 페이지의 콘텐츠와 후속 탐색 위치를 표현한다.

### 설계 결정

- 콘텐츠 타입만 Generic으로 정의한다.
- 불변 객체로 구성한다.
- `content`: 현재 페이지의 콘텐츠 목록
- `nextCursor` (`Cursor?`): 다음 페이지의 탐색 기준 위치 → 없으면 `null`
- `hasNext`: nextCursor의 존재 여부로 산출
- `map()`: 탐색 위치 정보를 유지하면서 콘텐츠를 변환
- 페이지 크기 및 페이지네이션 정책 정보를 포함하지 않는다.
- 페이지 구성 로직, 토큰 변환 및 HTTP 응답 처리에 관여하지 않는다.
- 콘텐츠 목록은 방어적 복사를 통해 구조적 불변성을 보장한다.
- 개별 콘텐츠 객체의 깊은 불변성은 보장 범위에 포함하지 않는다.

### 확장 고려 사항

- 이전 페이지 탐색은 향후 확장 대상으로 고려하되 현재 구현 범위에서는 제외한다.
- 전체 데이터 건수 및 전체 페이지 수는 제공하지 않는다.

## 페이지 구성 로직

### 책임 정의

조회 결과로 현재 페이지의 콘텐츠를 구성하고 후속 탐색 위치를 결정하여 CursorSlice를 생성한다.

### 설계 결정

- 구성 요소의 명칭은 CursorSliceFactory로 정의한다.
- 입력은 정렬된 조회 결과, 적용된 페이지 사이즈, Cursor 추출 함수로 구성한다.
- 호출자는 페이지 사이즈보다 한 건 더 조회하도록 한다.
- 조회 결과가 페이지 사이즈를 초과하면 다음 페이지가 존재하는 것으로 판단한다.
- 콘텐츠는 페이지 크기 이내로 구성한다.
- 다음 페이지가 존재할 때만 마지막 반환 객체에서 Cursor를 추출한다.
- 내부 상태를 관리하지 않는다.
- 실제 데이터 조회, 정렬, 페이지네이션 정책 결정 및 토큰 변환에 관여하지 않는다.
- 적용된 페이지 사이즈는 양의 정수여야 하며, 유효하지 않은 값이 전달된 경우 예외를 발생시킨다.

## 페이지 크기 정책

### 책임 정의

페이지 크기에 대한 정책을 정의하고, 요청값에 따라 실제 적용할 페이지 크기를 결정한다.

### 설계 결정

- 불변 객체로 구성하며, PageSizePolicy로 명명한다.
- `defaultSize`: 페이지 크기 미지정 시 적용할 기본값
- `maxSize`: 허용하는 최대 페이지 크기
- 정책값은 `0 < defaultSize ≤ maxSize`를 만족해야 한다.
- 요청값에 따라 다음 규칙을 적용한다.

  | 요청값 | 처리 규칙 |
  | --- | --- |
  | 미지정 | defaultSize 적용 |
  | 0 이하 | 예외 발생 |
  | maxSize 초과 | maxSize 적용 |
  | 유효 범위 이내 | 요청값 그대로 적용 |

### 책임 범위 제한

- 구체적인 정책값은 사용하는 측에서 정의한다.
- 정렬 기준 및 탐색 위치에 관여하지 않는다.
- 페이지 구성 및 HTTP 요청·응답 처리에 관여하지 않는다.

## 검증 및 테스트

### 검증 방식

- 페이지네이션 핵심 계층의 동작 계약을 독립적인 단위 테스트로 검증한다.
- 특정 도메인, 데이터베이스 및 Spring Context에 의존하지 않는다.
- 실제 도메인의 조회 로직과 페이지네이션 연동에 대한 검증은 도메인 적용 단계에서 별도 수행한다.

### 테스트 구현 원칙

- 테스트에 필요한 구체적인 Cursor 구현체 및 콘텐츠 모델은 테스트 전용 Fixture로 정의한다.
- Fixture는 테스트 패키지에 포함하며 테스트 코드와 함께 형상 관리한다.
- 공통 모듈의 실제 동작을 검증하며 불필요한 Mock은 사용하지 않는다.
- 공통 모듈의 프로덕션 코드는 직접 구현하고,
- 합의된 테스트 명세에 따른 테스트 코드 구현은 어시스턴트에 위임한다.
- Fixture의 구체적인 구조 및 Codex 구현 요청 프롬프트는 테스트 구현 단계에서 결정한다.

### 검증 대상 및 시나리오

#### CursorCodec

- 인코딩 및 디코딩 왕복 정합성
- 탐색 위치 구성 속성의 값과 자료형 보존
- Base64URL without Padding 인코딩 규칙 준수
- 유효하지 않은 토큰의 디코딩 실패
- 유효하지 않은 JSON 구조의 역직렬화 실패
- 지정된 Cursor 타입으로 복원할 수 없는 데이터에 대한 예외 처리
- Padding이 포함된 토큰의 디코딩 실패
- 비정규 Base64URL 표현의 디코딩 실패
- UTF-8 이외의 문자 인코딩 및 유효하지 않은 UTF-8 바이트에 대한 디코딩 실패

#### CursorSlice

- nextCursor 존재 여부에 따른 hasNext 산출
- map()을 통한 콘텐츠 변환
- 콘텐츠 변환 전후의 순서 및 건수 유지
- 콘텐츠 변환 이후에도 탐색 위치 정보 유지
- 생성 이후 원본 리스트 변경에 대한 비간섭
- 콘텐츠 목록에 대한 외부 변경 차단

#### CursorSliceFactory

- 조회 결과가 없는 경우
- 조회 결과가 페이지 크기보다 작은 경우
- 조회 결과가 페이지 크기와 동일한 경우
- 조회 결과가 페이지 크기를 초과하는 경우
- 마지막 반환 객체를 기준으로 다음 Cursor 생성
- 다음 페이지가 존재하지 않을 때 Cursor 추출 함수 미호출
- 유효하지 않은 페이지 크기에 대한 예외 처리

#### PageSizePolicy

- 유효한 기본 및 최대 페이지 사이즈 정책 생성
- 유효하지 않은 정책값에 대한 예외 처리
- 페이지 사이즈 미지정 시 기본값 적용
- 유효 범위 내 요청값 유지
- 최대 페이지 사이즈 초과 시 상한 적용
- 0 이하의 페이지 사이즈 요청에 대한 예외 처리

#### 검증 대상 제외

- Cursor는 Marker Interface이므로 독립적인 단위 테스트 대상에서 제외

## HTTP 계층 연동

### 설계 방향

- Spring MVC 기반 HTTP API에서 객체 목록을 제공하기 위한 Cursor 기반 페이지네이션을 지원한다.
- Spring MVC에서 제공하는 확장 지점을 활용하여 페이지네이션 요청 해석 및 응답 구성을 자동화한다.
- 엔드포인트 단위의 Annotation 선언을 통해 페이지네이션 적용 여부와 정책을 명시한다.
- 핵심 계층과 HTTP 연동 계층의 책임을 분리하되,
- 다른 프레임워크 및 실행 환경을 지원하기 위한 별도의 추상화는 도입하지 않는다.
- 공통 모듈은 페이지네이션에 필요한 HTTP 연동 기능만을 제공하며, 개별 엔드포인트의 정상적인 HTTP 응답 구성은 엔드포인트 구현자의 책임으로 한다.

### 구성 요소

| 구성 요소 | 책임 |
| --- | --- |
| `CursorPaginated` | 엔드포인트의 페이지네이션 계약 및 정책 선언 |
| `CursorRequest<C>` | 해석된 페이지네이션 요청 표현 |
| `PaginationContractValidator` | 애플리케이션 시작 시 페이지네이션 계약 검증 |
| `CursorArgumentResolver` | HTTP 요청 해석 및 요청 모델 구성 |
| `CursorResponseBodyAdvice` | HTTP 응답 본문 및 페이지 탐색 헤더 구성 |

#### CursorPaginated

페이지네이션이 적용되는 엔드포인트와 해당 엔드포인트의 페이지 크기 정책을 선언하는 Annotation

- 메서드 레벨에 선언한다.
- Runtime Retention을 적용한다.
- defaultSize, maxSize를 속성으로 정의한다.
- 정책값에는 기본값을 부여하지 않으며, 각 엔드포인트에서 명시적으로 선언한다.
- 요청 및 응답 처리의 공통 적용 조건으로 활용한다.
- 별도의 페이지네이션 관련 Annotation은 정의하지 않는다.

#### CursorRequest

HTTP 요청으로부터 해석된 페이지네이션 요청 정보를 표현하는 불변 모델

Generic Type Parameter `C`는 Cursor 구현 타입으로 제한한다.

| 속성 | 타입 | 의미 |
| --- | --- | --- |
| `size` | `Int` | 정책이 적용된 실제 페이지 크기 |
| `cursor` | `C?` | 탐색 시작 위치. 최초 페이지 요청인 경우 null |

- 인코딩된 Cursor 토큰이 아닌 복원된 Cursor 객체를 보유한다.
- 도메인별 조회 조건 및 정렬 조건은 포함하지 않는다.

#### PaginationContractValidator

애플리케이션 시작 시 Spring MVC에 등록된 엔드포인트의 페이지네이션 선언 계약 및 MVC 확장 지점에 대한 적용 계약을 검증

##### 검증 규칙

- CursorPaginated가 선언된 엔드포인트는 정확히 하나의 CursorRequest 파라미터를 가져야 한다.
- 반환 타입은 CursorSlice여야 한다.
- CursorRequest의 Generic에서 구체적인 Cursor 타입을 식별할 수 있어야 한다.
- 엔드포인트별 기대 Cursor 타입을 등록한다.
- 기대 Cursor 타입의 등록 및 조회에는 구체적인 Controller 타입과 브리지 해소가 적용된 메서드 식별자를 일관되게 사용한다.
- CursorRequest, CursorSlice를 입출력으로 사용하면 CursorPaginated로 엔드포인트를 선언한다.
- 선언된 페이지 크기 정책의 유효성은 PageSizePolicy를 활용하여 검증한다.
- Spring MVC에 등록된 처리기의 순서 및 적용 조건을 기준으로 CursorRequest에 CursorArgumentResolver가 선택되는지 검증한다.
- 동일한 방식으로 CursorSlice에 RequestResponseBodyMethodProcessor가 선택되는지 검증한다.
- Generic 타입 파라미터를 선언한 Cursor 구현체는 허용하지 않는다.

##### 책임 범위 제한

- 페이지네이션의 선언 계약, 정책 및 타입 계약, MVC 처리기 선택에 관한 적용 계약으로 검증 범위를 한정한다.
- MVC 처리기 선택 검증은 페이지네이션 모듈을 적용하기 위한 구조적 조건의 검증이며, 개별 HTTP 요청에서 해당 처리기의 실제 실행을 보장하지 않는다.
- MVC 처리기 선택 전후의 실행 흐름 제어에 관여하지 않는다.
- HTTP 상태 코드 및 응답 본문 전송 가능 여부 등 개별 엔드포인트의 HTTP 응답 계약은 검증하지 않는다.

##### 실패 처리

- 계약 위반은 개발자의 잘못된 선언으로 간주한다.
- 위반이 발생한 메서드 및 위반 내용을 식별할 수 있는 예외를 발생시킨다.
- 계약 위반이 존재하는 경우 애플리케이션 시작을 실패시킨다.

#### CursorArgumentResolver

HandlerMethodArgumentResolver를 활용하여 HTTP 요청으로부터 CursorRequest를 구성

##### 적용 조건

- CursorPaginated가 선언된 메서드의 CursorRequest 타입 파라미터를 대상으로 한다.

##### 처리 규칙

- 페이지네이션 요청 파라미터인 size와 cursor는 URI Query Parameter로만 전달받는다.
- Query Parameter 이외의 요청 데이터에 포함된 동명의 파라미터는 페이지네이션 요청 해석 대상에서 제외한다.
- 다음 페이지 URI의 원시 Query Parameter 보존을 위해 Query String의 URI 구문 유효성을 검증한다.
- URI Query로 유효하게 표현할 수 없는 Query String은 HTTP 400으로 처리하며, 도메인별 파라미터의 의미 및 값은 검증하지 않는다.
- Annotation에 선언된 정책값을 기반으로 PageSizePolicy를 적용한다.
- 요청 파라미터의 Cursor 토큰을 CursorCodec을 활용하여 지정된 Cursor 타입으로 복원한다.
- 해석된 페이지 크기 및 Cursor 객체를 CursorRequest로 구성한다.
- 페이지 크기 요청값은 Int로 표현 가능한 정수 범위로 제한하며, 범위를 벗어난 입력은 HTTP 400으로 처리한다.

  | 요청 파라미터 | 입력 조건 | 처리 |
  | --- | --- | --- |
  | `size` | 미지정 | 기본 페이지 크기 적용 |
  | `size` | 유효 범위 내 정수 | 요청값 유지 |
  | `size` | 최댓값 초과 | 최대 페이지 크기 적용 |
  | `size` | 0 이하, 빈 문자열, 정수가 아닌 값 | HTTP 400 |
  | `cursor` | 미지정 | `null` |
  | `cursor` | 유효한 토큰 | Cursor 객체로 복원 |
  | `cursor` | 빈 문자열 또는 유효하지 않은 토큰 | HTTP 400 |

- 동일한 페이지네이션 Query Parameter가 중복 전달된 경우 HTTP 400으로 처리한다.
- 도메인별 조회 조건과 Cursor 구성 속성의 도메인 유효성은 검증하지 않는다.

#### CursorResponseBodyAdvice

ResponseBodyAdvice를 활용하여 CursorSlice를 실제 HTTP 응답으로 변환

##### 적용 조건

- CursorPaginated가 선언된 메서드의 CursorSlice 반환값을 대상으로 한다.

##### 응답 본문

- CursorSlice의 content를 응답 본문으로 반환한다.
- 별도의 Wrapper 객체를 사용하지 않으며, JSON Array 형태로 응답한다.

##### 페이지 탐색 헤더

- nextCursor가 존재하면 등록된 기대 Cursor 타입과 실제 클래스 타입의 정확한 일치 여부를 검증한다. 하위 타입은 허용하지 않는다.
- 타입 불일치 시 개발자의 계약 위반으로 처리한다(HTTP 500).
- 타입 일치 시 CursorCodec을 활용하여 Cursor 토큰을 생성한다.
- 기존 요청 URI의 경로 및 Query Parameter를 유지한다.
- 기존 cursor 파라미터는 인코딩된 이름을 포함하여 식별하고 새로운 토큰으로 교체하거나, 존재하지 않는 경우 추가한다.
- cursor 이외의 Query Parameter는 원시 인코딩 표현 및 중복 값을 유지한다.
- 페이지 크기 정책의 적용 여부와 관계없이 기존 size 요청값을 유지한다.
- 다음 페이지의 전체 URI를 HTTP Link 헤더에 rel=”next”로 제공한다.
- 기존 Link 헤더가 존재하는 경우 덮어쓰지 않고 추가한다.
- nextCursor가 존재하지 않는 경우 다음 페이지 Link를 생성하지 않는다.

#### 사용 형태

```kotlin
@CursorPaginated(defaultSize = 250, maxSize = 250)
fun findAll(
    @RequestParam startDate: LocalDate,
    @RequestParam endDate: LocalDate,
    request: CursorRequest<TransactionCursor>,
): CursorSlice<TransactionResponse>
```

> [!NOTE]
> Controller에서는 페이지네이션 정책과 입출력 계약만 선언, HTTP 요청 해석 및 응답 변환 로직을 직접 구현하지 않음.

### 검증 및 테스트

#### 검증 방식 및 구현 원칙

- 핵심 계층의 독립적인 단위 테스트와 별도로 Spring MVC 연동 테스트를 수행한다.
- 테스트 전용 Controller 및 Fixture를 활용한다.
- 실제 도메인 및 데이터베이스는 의존하지 않는다.
- 프로덕션 코드는 직접 구현하고,
- 합의된 테스트 명세에 따른 테스트 코드 구현은 어시스턴트에 위임한다.
- 구체적인 테스트 환경 구성 및 Fixture 정의는 테스트 구현 단계에서 결정한다.
- Servlet Container 및 실제 MVC 매핑 동작에 의존하는 회귀 시나리오는 실제 HTTP 요청을 통해 검증한다.

#### 검증 대상 및 시나리오

##### 페이지네이션 계약 검증

- 유효한 페이지네이션 계약 선언 시 정상적인 애플리케이션 초기화
- 유효하지 않은 페이지 크기 정책 선언 검출
- 요청 파라미터 누락 및 중복 선언 검출
- 유효하지 않은 반환 타입 검출
- 구체적인 Cursor 타입을 식별할 수 없는 선언 검출
- Annotation 선언 누락 검출
- CursorArgumentResolver보다 다른 ArgumentResolver가 우선 선택되는 선언 검출
  - RequestBody 및 ModelAttribute가 선언된 CursorRequest
- RequestResponseBodyMethodProcessor가 선택되지 않는 선언 검출
  - HTTP 응답 본문 처리 계약 누락
  - ModelAttribute Annotation이 선언된 엔드포인트
- Generic 타입 파라미터를 선언한 Cursor 구현체 검출
- 동일한 상속 메서드를 사용하는 서로 다른 Controller 간 기대 Cursor 타입의 독립적인 등록 및 조회
- MVC에 브리지 메서드가 등록된 엔드포인트의 기대 Cursor 타입 등록 및 조회 정합성

##### HTTP 요청 처리

- 페이지 크기 미지정 시 기본값 적용
- 유효한 페이지 크기 요청값 유지 및 상한 적용
- Cursor 미지정 및 유효한 Cursor 토큰에 대한 요청 모델 구성
- 유효하지 않은 페이지 크기 및 Cursor 요청에 대한 HTTP 400 응답
- 중복 페이지네이션 Query Parameter에 대한 HTTP 400 응답
- Int 범위를 벗어난 페이지 크기 요청에 대한 HTTP 400 응답
- 인코딩된 이름의 페이지네이션 Query Parameter 해석 및 중복 검출
- Form Body에만 존재하는 동명의 파라미터에 대한 비간섭
- Query Parameter와 Form Body에 동명의 파라미터가 존재하는 경우 Query Parameter만 적용
- 동일한 상속 메서드를 사용하는 서로 다른 Controller의 구체 Cursor 타입에 따른 토큰 복원
- 잘못된 Percent Encoding을 포함하는 Query String에 대한 HTTP 400 응답
- MVC에 브리지 메서드가 등록된 엔드포인트에서 기대 Cursor 타입에 따른 토큰 복원

##### HTTP 응답 처리

- 콘텐츠의 JSON Array 응답 변환
- 기대 Cursor 타입과 실제 Cursor 타입 일치 시 다음 페이지 Link 생성
- Cursor 타입 불일치 시 HTTP 500 응답
- 기존 요청 경로 및 Query Parameter 유지
- 기존 Cursor 토큰 교체 또는 신규 추가
- 기존 Link 헤더 보존
- 마지막 페이지에서 다음 페이지 Link 미생성
- 페이지네이션이 적용되지 않은 엔드포인트에 대한 비간섭
- 기대 Cursor 타입의 하위 타입 반환 시 HTTP 500 응답
- 인코딩된 이름의 cursor 파라미터 교체
- 원시 `=` 문자를 포함한 Query Parameter 보존
- 인코딩된 구분 문자 및 중복 Query Parameter 보존
- 동일한 상속 메서드를 사용하는 서로 다른 Controller의 기대 Cursor 타입에 따른 응답 검증
- 정상적으로 인코딩된 Query Parameter의 원시 표현 보존 및 발급된 다음 페이지 Link를 통한 후속 요청 정합성
- MVC에 브리지 메서드가 등록된 엔드포인트에서 기대 Cursor 타입에 따른 응답 검증 및 다음 페이지 Link 생성

### 개발 범위 제외

Swagger 및 OpenAPI 명세 연동은 별도의 기술 부채로 관리한다.

- 기존 다형성 DTO의 스키마 표현 문제와 함께 별도 기술 검토를 진행
- 인증 기술 검토 시기에 맞추어 대응 방향을 추가로 결정