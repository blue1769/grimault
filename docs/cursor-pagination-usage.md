# Keyset Pagination 사용 가이드

## 개요

Keyset Pagination 공통 모듈은 도메인 및 데이터 접근 기술에 독립적인 페이지네이션 핵심 기능과 Spring MVC 기반 HTTP 연동 기능을 제공한다.

도메인별 정렬 기준, Cursor 모델 및 데이터 조회 로직을 구현하고 Controller에 페이지네이션 계약을 선언하는 것만으로 사용할 수 있다.

- 모듈 패키지: `com.blustar.grimault.global.pagination`
- HTTP 연동 패키지: `com.blustar.grimault.global.pagination.web`
- [설계 및 구현 문서](cursor-pagination-design.md)

## 1. 적용 절차

Account API를 예제로 설명한다. 해당 예제는 실제 개발 DB를 활용한 PoC에서 검증한 적용 방식을 기반으로 한다.

### 1.1. Cursor 정의

조회 결과의 정렬 기준에 대응하는 Cursor 구현체를 정의한다.

```kotlin
import com.blustar.grimault.global.pagination.Cursor

data class AccountCursor(
    val name: String,
    val id: Int,
) : Cursor
```

- Cursor는 불변 객체로 정의한다.
- Cursor 구현체 자체에는 Generic 타입 파라미터를 선언하지 않는다.
- 정렬 기준과 Cursor 구성 속성은 탐색 위치의 유일성을 보장해야 한다.

예제에서는 `name ASC, id ASC`를 정렬 기준으로 사용하며, 동일한 이름을 가진 계정 간의 탐색 위치는 `id`로 구분한다.

### 1.2. Repository 구현

Cursor를 기준으로 다음 페이지의 조회 조건을 구성한다.

Spring Data JPA Specification을 사용하는 경우 다음과 같이 구현할 수 있다.

```kotlin
fun after(cursor: AccountCursor?): Specification<Account> =
    Specification { root, _, cb ->
        if (cursor == null) {
            cb.conjunction()
        } else {
            val name = root.get<String>("name")
            val id = root.get<Int>("id")

            cb.or(
                cb.greaterThan(name, cursor.name),
                cb.and(
                    cb.equal(name, cursor.name),
                    cb.greaterThan(id, cursor.id),
                ),
            )
        }
    }
```

기존 조회 조건에 Keyset 조회 조건을 결합하고, 정렬 기준 및 조회 건수를 지정한다.

```kotlin
fun findAll(
    isActive: Boolean?,
    subtypes: List<AccountSubtype>,
    size: Int,
    cursor: AccountCursor?,
): List<Account> {
    val specification = Specification.allOf(
        AccountSpecifications.isActive(isActive),
        AccountSpecifications.subtypesIn(subtypes),
        AccountSpecifications.excludeCapital(),
        AccountSpecifications.after(cursor),
    )

    val sort = Sort.by(Sort.Direction.ASC, "name", "id")

    return repository.findBy(specification) {
        it.sortBy(sort).limit(size + 1).all()
    }
}
```

**Repository 구현 규칙**

- 최초 페이지 요청에서는 Keyset 조회 조건을 적용하지 않는다.
- 기존 도메인별 조회 조건과 Keyset 조회 조건을 함께 적용한다.
- 정렬 기준과 Keyset 비교 조건은 일치해야 한다.
- 다음 페이지의 존재 여부를 판단할 수 있도록 `size + 1`건을 조회한다.
- Offset 및 전체 건수 조회는 필요하지 않다.

### 1.3. Service 구현

`CursorSliceFactory.create()`를 사용하여 조회 결과로부터 현재 페이지를 구성한다.

```kotlin
import com.blustar.grimault.global.pagination.CursorSlice
import com.blustar.grimault.global.pagination.CursorSliceFactory

fun findAll(
    isActive: Boolean?,
    kinds: List<String>?,
    size: Int,
    cursor: AccountCursor?,
): CursorSlice<AccountResponse> {
    val accounts = queryRepository.findAll(
        isActive,
        parseSubtypes(kinds),
        size,
        cursor,
    )

    val slice = CursorSliceFactory.create(accounts, size) {
        AccountCursor(it.name, requireNotNull(it.id))
    }

    val openingBalances = slice.content
        .map { requireNotNull(it.id) }
        .let { openingBalanceService.findAll(it) }

    return slice.map {
        AccountResponse.from(
            it,
            openingBalances.getValue(requireNotNull(it.id)),
        )
    }
}
```

`CursorSliceFactory.create()`는 다음 작업을 수행한다.

- 조회 결과로부터 페이지 크기 이내의 콘텐츠 구성
- 다음 페이지 존재 여부 판단
- 다음 페이지가 존재하는 경우 마지막 반환 객체로부터 Cursor 생성

`CursorSlice.map()`은 페이지 탐색 정보를 유지하면서 콘텐츠를 변환한다.

추가 조회 및 DTO 변환 등의 비즈니스 로직은 페이지 구성이 완료된 `content`를 대상으로 수행할 수 있다.

### 1.4. Controller 구현

`@CursorPaginated`를 선언하고 `CursorRequest<C>` 및 `CursorSlice<T>`를 입출력 타입으로 사용한다.

```kotlin
import com.blustar.grimault.global.pagination.CursorSlice
import com.blustar.grimault.global.pagination.web.CursorPaginated
import com.blustar.grimault.global.pagination.web.CursorRequest

@CursorPaginated(defaultSize = 3, maxSize = 10)
@GetMapping
fun findAll(
    @RequestParam(required = false) isActive: Boolean?,
    @RequestParam(required = false) kinds: List<String>?,
    request: CursorRequest<AccountCursor>,
): CursorSlice<AccountResponse> {
    return service.findAll(
        isActive,
        kinds,
        request.size,
        request.cursor,
    )
}
```

`CursorRequest<C>`는 HTTP 요청으로부터 해석된 다음 정보를 제공한다.

| 속성 | 타입 | 설명 |
| --- | --- | --- |
| `size` | `Int` | 페이지 크기 정책이 적용된 실제 조회 크기 |
| `cursor` | `C?` | 복원된 Cursor 객체. 최초 페이지 요청 시 null |

Controller에서는 Cursor 토큰의 변환, 페이지 크기 정책 적용 및 Link 헤더 생성을 직접 구현하지 않는다.

#### Controller 선언 규칙

- `@CursorPaginated`에 기본 및 최대 페이지 크기를 명시한다.
- 페이지 크기 정책은 `0 < defaultSize ≤ maxSize`를 만족해야 한다.
- 정확히 하나의 `CursorRequest<C>` 파라미터를 선언한다.
- Generic에는 구체적인 Cursor 구현 타입을 지정한다.
- 반환 타입은 `CursorSlice<T>`로 선언하고 HTTP Response Body 처리 계약을 충족해야 한다.
- 반환하는 `nextCursor`의 실제 클래스는 요청에 선언된 Cursor 타입과 정확히 일치해야 한다.

선언 계약 및 MVC 처리기 선택 계약 위반 시 애플리케이션 시작이 실패한다. 반환 Cursor 타입 불일치는 요청 처리 시 계약 위반으로 처리된다.

## 2. HTTP API 사용법

### 2.1. 요청 파라미터

페이지네이션 파라미터는 URI Query Parameter로 전달한다.

| 파라미터 | 설명 |
| --- | --- |
| `size` | 요청 페이지 크기. 생략 시 기본값 적용 |
| `cursor` | 다음 페이지 탐색 토큰. 최초 요청 시 생략 |

기존 도메인별 조회 파라미터와 함께 사용할 수 있다.

```http
GET /accounts?isActive=true&kinds=BANK,CASH&size=3
```

### 2.2. 응답

응답 본문은 기존 목록 API와 동일한 JSON Array 형태로 제공된다.

다음 페이지가 존재하면 HTTP Link 헤더가 함께 반환된다.

```http
HTTP/1.1 200
Content-Type: application/json
Link: <http://localhost:8080/accounts?isActive=true&kinds=BANK,CASH&size=3&cursor=TOKEN>; rel="next"
```

`TOKEN`은 실제 발급되는 Cursor 토큰을 나타낸다.

별도의 응답 Wrapper 객체는 사용하지 않는다.

### 2.3. 다음 페이지 탐색

클라이언트는 Link 헤더의 `rel="next"` URI를 사용하여 다음 페이지를 요청한다.

- 기존 조회 조건 및 페이지 크기 요청값은 다음 URI에 유지된다.
- 기존 Cursor 토큰은 새로운 토큰으로 교체된다.
- 마지막 페이지에서는 `rel="next"` Link가 생성되지 않는다.
- 조회 결과가 없는 경우 빈 JSON Array를 반환하며 다음 페이지 Link를 생성하지 않는다.
- 조회 조건이나 정렬 기준을 변경할 경우 Cursor 없이 최초 페이지부터 요청한다.

클라이언트는 Cursor 토큰의 내부 구조에 의존하거나 직접 생성할 필요가 없다.

### 2.4. 요청값 처리

| 입력 조건 | 처리 |
| --- | --- |
| `size` 미지정 | 기본 페이지 크기 적용 |
| 유효 범위 내 `size` | 요청값 유지 |
| 최대 페이지 크기 초과 | 최대 페이지 크기 적용 |
| 0 이하, 빈 문자열, Int 범위 초과 또는 정수가 아닌 `size` | HTTP 400 |
| `cursor` 미지정 | 최초 페이지 조회 |
| 유효한 Cursor 토큰 | 지정된 Cursor 타입으로 복원 |
| 비어 있거나 유효하지 않은 Cursor 토큰 | HTTP 400 |
| 동일한 페이지네이션 파라미터 중복 전달 | HTTP 400 |
| URI 구문에 부합하지 않는 Query String | HTTP 400 |

## 3. 책임 범위

| 공통 모듈 | 도메인 구현 |
| --- | --- |
| 페이지 크기 정책 적용 | 엔드포인트별 정책값 결정 |
| Cursor 직렬화 및 역직렬화 | Cursor 모델 정의 |
| 페이지 구성 및 다음 Cursor 생성 | 정렬 기준 및 조회 조건 구성 |
| 콘텐츠 변환 시 탐색 정보 유지 | 비즈니스 로직 및 DTO 변환 |
| HTTP 요청 해석 및 Link 헤더 생성 | Cursor 속성의 도메인 유효성 검증 |
| 페이지네이션 선언 계약 검증 | 개별 엔드포인트의 HTTP 응답 계약 보장 |

현재 구현은 정방향 페이지 탐색만 지원하며 전체 데이터 건수, 전체 페이지 수 및 이전 페이지 탐색 기능은 제공하지 않는다.

## 4. 적용 시 검증 항목

공통 모듈의 독립적인 동작 계약은 모듈 자체의 자동화 테스트에서 검증한다.

개별 도메인에 적용할 때는 다음 항목을 중심으로 검증한다.

- 정렬 기준과 Keyset 조회 조건의 정합성
- 동일한 정렬 속성값을 가진 데이터 간 탐색
- 연속 페이지 탐색 시 데이터 중복 및 누락 여부
- 기존 조회 조건과 Keyset 조회 조건의 결합
- 페이지 구성 전후의 비즈니스 로직 및 응답 데이터 정합성
- 실제 HTTP 응답 본문 및 Link 헤더
