package com.blustar.grimault.global.config

import com.blustar.grimault.domain.ledger.dto.UpdateTransactionRequest
import jakarta.validation.Validator
import jakarta.validation.constraints.Digits
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Positive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.openapitools.jackson.nullable.JsonNullable
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.autoconfigure.ImportAutoConfiguration
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Import
import tools.jackson.databind.json.JsonMapper

@SpringBootTest(
    classes = [JsonNullableIntegrationTest.Config::class],
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
)
class JsonNullableIntegrationTest @Autowired constructor(
    private val jsonMapper: JsonMapper,
    private val validator: Validator,
) {

    @Configuration(proxyBeanMethods = false)
    @Import(JacksonConfig::class)
    @ImportAutoConfiguration(JacksonAutoConfiguration::class, ValidationAutoConfiguration::class)
    class Config

    @Test
    fun `모든 속성을 생략하면 모두 undefined 상태이며 검증을 통과한다`() {
        // Arrange
        val json = "{}"

        // Act
        val request = jsonMapper.readValue(json, UpdateTransactionRequest::class.java)
        val violations = validator.validate(request)

        // Assert
        assertEquals(JsonNullable.undefined<Any>(), request.date)
        assertEquals(JsonNullable.undefined<Any>(), request.amount)
        assertEquals(JsonNullable.undefined<Any>(), request.description)
        assertEquals(JsonNullable.undefined<Any>(), request.accountId)
        assertEquals(JsonNullable.undefined<Any>(), request.categoryItemId)
        assertEquals(JsonNullable.undefined<Any>(), request.sourceAccountId)
        assertEquals(JsonNullable.undefined<Any>(), request.targetAccountId)
        assertEquals(JsonNullable.undefined<Any>(), request.merchant)
        assertEquals(JsonNullable.undefined<Any>(), request.paymentMethod)
        assertEquals(JsonNullable.undefined<Any>(), request.tags)
        assertEquals(JsonNullable.undefined<Any>(), request.isWaste)
        assertTrue(violations.isEmpty(), violations.toString())
    }

    @Test
    fun `description에 null을 전달하면 명시적 null 상태이며 NotNull을 위반한다`() {
        // Arrange
        val json = """{"description": null}"""

        // Act
        val request = jsonMapper.readValue(json, UpdateTransactionRequest::class.java)
        val violations = validationViolations(request)

        // Assert
        assertEquals(JsonNullable.of<String>(null), request.description)
        assertEquals(setOf("description" to NotNull::class.java), violations)
    }

    @Test
    fun `description에 식비를 전달하면 값을 보존하고 검증을 통과한다`() {
        // Arrange
        val json = """{"description": "식비"}"""

        // Act
        val request = jsonMapper.readValue(json, UpdateTransactionRequest::class.java)
        val violations = validator.validate(request)

        // Assert
        assertEquals(JsonNullable.of("식비"), request.description)
        assertTrue(violations.isEmpty(), violations.toString())
    }

    @Test
    fun `description에 공백을 전달하면 Pattern을 위반한다`() {
        // Arrange
        val json = """{"description": " "}"""

        // Act
        val request = jsonMapper.readValue(json, UpdateTransactionRequest::class.java)
        val violations = validationViolations(request)

        // Assert
        assertEquals(setOf("description" to Pattern::class.java), violations)
    }

    @Test
    fun `merchant에 null을 전달하면 명시적 null 상태이며 검증을 통과한다`() {
        // Arrange
        val json = """{"merchant": null}"""

        // Act
        val request = jsonMapper.readValue(json, UpdateTransactionRequest::class.java)
        val violations = validator.validate(request)

        // Assert
        assertEquals(JsonNullable.of<String>(null), request.merchant)
        assertTrue(violations.isEmpty(), violations.toString())
    }

    @Test
    fun `amount에 0을 전달하면 Positive를 위반한다`() {
        // Arrange
        val json = """{"amount": 0}"""

        // Act
        val request = jsonMapper.readValue(json, UpdateTransactionRequest::class.java)
        val violations = validationViolations(request)

        // Assert
        assertEquals(setOf("amount" to Positive::class.java), violations)
    }

    @Test
    fun `amount에 소수 셋째 자리까지 전달하면 Digits를 위반한다`() {
        // Arrange
        val json = """{"amount": 100.123}"""

        // Act
        val request = jsonMapper.readValue(json, UpdateTransactionRequest::class.java)
        val violations = validationViolations(request)

        // Assert
        assertEquals(setOf("amount" to Digits::class.java), violations)
    }

    @Test
    fun `accountId에 음수를 전달하면 Positive를 위반한다`() {
        // Arrange
        val json = """{"accountId": -1}"""

        // Act
        val request = jsonMapper.readValue(json, UpdateTransactionRequest::class.java)
        val violations = validationViolations(request)

        // Assert
        assertEquals(setOf("accountId" to Positive::class.java), violations)
    }

    @Test
    fun `isWaste에 false를 전달하면 값을 보존하고 검증을 통과한다`() {
        // Arrange
        val json = """{"isWaste": false}"""

        // Act
        val request = jsonMapper.readValue(json, UpdateTransactionRequest::class.java)
        val violations = validator.validate(request)

        // Assert
        assertEquals(JsonNullable.of(false), request.isWaste)
        assertTrue(violations.isEmpty(), violations.toString())
    }

    private fun validationViolations(request: UpdateTransactionRequest) =
        validator.validate(request).map {
            it.propertyPath.toString() to it.constraintDescriptor.annotation.annotationClass.java
        }.toSet()
}
