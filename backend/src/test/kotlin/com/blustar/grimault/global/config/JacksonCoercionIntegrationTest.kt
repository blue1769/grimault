package com.blustar.grimault.global.config

import com.blustar.grimault.domain.ledger.dto.UpdateTransactionRequest
import org.junit.jupiter.api.Assertions.assertAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.openapitools.jackson.nullable.JsonNullable
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.ImportAutoConfiguration
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import tools.jackson.databind.exc.MismatchedInputException
import tools.jackson.databind.json.JsonMapper
import java.math.BigDecimal

@SpringBootTest(
    classes = [JacksonCoercionIntegrationTest.Config::class],
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
)
class JacksonCoercionIntegrationTest @Autowired constructor(
    private val jsonMapper: JsonMapper,
) {

    @Configuration(proxyBeanMethods = false)
    @Import(JacksonConfig::class)
    @ImportAutoConfiguration(JacksonAutoConfiguration::class)
    class Config

    data class PlainScalars(
        val integer: Int? = null,
        val decimal: BigDecimal? = null,
        val boolean: Boolean? = null,
        val text: String? = null,
    )

    data class NullableScalars(
        val integer: JsonNullable<Int> = JsonNullable.undefined(),
        val decimal: JsonNullable<BigDecimal> = JsonNullable.undefined(),
        val boolean: JsonNullable<Boolean> = JsonNullable.undefined(),
        val text: JsonNullable<String> = JsonNullable.undefined(),
    )

    @Test
    fun `정수와 소수와 불리언과 문자열은 선언된 타입으로 읽는다`() {
        // Arrange
        val json = """{"integer": 8, "decimal": 1500.25, "boolean": false, "text": "식비"}"""

        // Act
        val plain = jsonMapper.readValue(json, PlainScalars::class.java)
        val wrapped = jsonMapper.readValue(json, NullableScalars::class.java)

        // Assert
        val amount = BigDecimal("1500.25")
        assertEquals(PlainScalars(8, amount, false, "식비"), plain)
        assertEquals(
            NullableScalars(JsonNullable.of(8), JsonNullable.of(amount), JsonNullable.of(false), JsonNullable.of("식비")),
            wrapped,
        )
    }

    @Test
    fun `문자열은 정수 속성에서 거부된다`() {
        // Arrange
        val json = """{"integer": "8"}"""

        // Act and Assert
        assertRejectedByBothDtos(json)
    }

    @Test
    fun `문자열은 BigDecimal 속성에서 거부된다`() {
        // Arrange
        val json = """{"decimal": "1500.25"}"""

        // Act and Assert
        assertRejectedByBothDtos(json)
    }

    @Test
    fun `문자열은 불리언 속성에서 거부된다`() {
        // Arrange
        val json = """{"boolean": "true"}"""

        // Act and Assert
        assertRejectedByBothDtos(json)
    }

    @Test
    fun `정수는 문자열 속성에서 거부된다`() {
        // Arrange
        val json = """{"text": 123}"""

        // Act and Assert
        assertRejectedByBothDtos(json)
    }

    @Test
    fun `불리언은 문자열 속성에서 거부된다`() {
        // Arrange
        val json = """{"text": true}"""

        // Act and Assert
        assertRejectedByBothDtos(json)
    }

    @Test
    fun `정수는 불리언 속성에서 거부된다`() {
        // Arrange
        val json = """{"boolean": 1}"""

        // Act and Assert
        assertRejectedByBothDtos(json)
    }

    @Test
    fun `소수는 불리언 속성에서 거부된다`() {
        // Arrange
        val json = """{"boolean": 1.5}"""

        // Act and Assert
        assertRejectedByBothDtos(json)
    }

    @Test
    fun `소수는 정수 속성에서 거부된다`() {
        // Arrange
        val json = """{"integer": 8.5}"""

        // Act and Assert
        assertRejectedByBothDtos(json)
    }

    @Test
    fun `소수는 문자열 속성에서 거부된다`() {
        // Arrange
        val json = """{"text": 123.5}"""

        // Act and Assert
        assertRejectedByBothDtos(json)
    }

    @Test
    fun `정수 JSON 숫자는 BigDecimal 속성에서 허용된다`() {
        // Arrange
        val json = """{"decimal": 1500}"""

        // Act
        val plain = jsonMapper.readValue(json, PlainScalars::class.java)
        val wrapped = jsonMapper.readValue(json, NullableScalars::class.java)

        // Assert
        val amount = BigDecimal("1500")
        assertEquals(amount, plain.decimal)
        assertEquals(JsonNullable.of(amount), wrapped.decimal)
    }

    @Test
    fun `JsonNullable 속성을 생략하면 undefined로 남는다`() {
        // Arrange
        val json = "{}"

        // Act
        val wrapped = jsonMapper.readValue(json, NullableScalars::class.java)

        // Assert
        assertEquals(NullableScalars(), wrapped)
    }

    @Test
    fun `JsonNullable 속성에 명시적 null을 전달하면 null 값이 존재한다`() {
        // Arrange
        val json = """{"integer": null, "decimal": null, "boolean": null, "text": null}"""

        // Act
        val wrapped = jsonMapper.readValue(json, NullableScalars::class.java)

        // Assert
        assertEquals(
            NullableScalars(JsonNullable.of(null), JsonNullable.of(null), JsonNullable.of(null), JsonNullable.of(null)),
            wrapped,
        )
    }

    @Test
    fun `거래 수정 요청의 금액 문자열은 역직렬화에서 거부된다`() {
        // Arrange
        val json = """{"amount": "1500"}"""

        // Act and Assert
        assertThrows<MismatchedInputException> {
            jsonMapper.readValue(json, UpdateTransactionRequest::class.java)
        }
    }

    private fun assertRejectedByBothDtos(json: String) {
        assertAll(
            { assertThrows<MismatchedInputException> { jsonMapper.readValue(json, PlainScalars::class.java) } },
            { assertThrows<MismatchedInputException> { jsonMapper.readValue(json, NullableScalars::class.java) } },
        )
    }
}
