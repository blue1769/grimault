package com.blustar.grimault.global.binding

import com.blustar.grimault.global.error.GlobalExceptionHandler
import java.net.URI
import org.json.JSONObject
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException

internal class IntegerBindingMvcTest {
    private val mvc = MockMvcBuilders.standaloneSetup(IntegerController())
        .setControllerAdvice(IntegerBindingAdvice(), GlobalExceptionHandler())
        .build()

    @ParameterizedTest
    @CsvSource(
        "12, 34",
        "42, 2147483648",
        "-2147483648, -9223372036854775808",
        "2147483647, 9223372036854775807",
    )
    fun `쿼리와 경로에서 primitive와 boxed 정수의 값과 경곗값을 유지한다`(intValue: Int, longValue: Long) {
        val values = listOf(intValue, longValue, intValue, longValue).map { it.toString() }

        for (uri in requestUris(values)) {
            val response = mvc.perform(get(uri)).andReturn().response

            assertEquals(200, response.status, uri.toString())
            val body = JSONObject(response.contentAsString)
            assertEquals(intValue, body.getInt("number"))
            assertEquals(longValue, body.getLong("amount"))
            assertEquals(intValue, body.getInt("optionalNumber"))
            assertEquals(longValue, body.getLong("optionalAmount"))
        }
    }

    @Test
    fun `선택적 정수 쿼리 파라미터를 생략하면 null로 바인딩한다`() {
        val uri = URI("/numbers?number=1&amount=2")

        val response = mvc.perform(get(uri)).andReturn().response

        assertEquals(200, response.status)
        val body = JSONObject(response.contentAsString)
        assertTrue(body.has("optionalNumber") && body.isNull("optionalNumber"))
        assertTrue(body.has("optionalAmount") && body.isNull("optionalAmount"))
    }

    @ParameterizedTest
    @ValueSource(strings = ["1%202", "%2012", "12%20", "0x10", "abc"])
    fun `쿼리와 경로에 공백이나 16진수 또는 정수가 아닌 문자열을 전달하면 400을 반환한다`(input: String) {
        for (name in names) {
            assertInvalidParameter(name, input)
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["number", "amount", "optionalNumber", "optionalAmount"])
    fun `빈 쿼리 파라미터를 명시하면 400을 반환한다`(name: String) {
        val uri = queryUri(valuesWith(name, ""))

        assertBadRequest(uri, name)
    }

    @ParameterizedTest
    @CsvSource(
        "number, 2147483648",
        "number, -2147483649",
        "optionalNumber, 2147483648",
        "optionalNumber, -2147483649",
        "amount, 9223372036854775808",
        "amount, -9223372036854775809",
        "optionalAmount, 9223372036854775808",
        "optionalAmount, -9223372036854775809",
    )
    fun `쿼리와 경로에서 정수 범위를 벗어나면 400을 반환한다`(name: String, input: String) {
        assertInvalidParameter(name, input)
    }

    private val names = listOf("number", "amount", "optionalNumber", "optionalAmount")

    private fun valuesWith(name: String, input: String) = names.map { if (it == name) input else "1" }

    private fun queryUri(values: List<String>) =
        URI("/numbers?" + names.zip(values).joinToString("&") { (name, value) -> "$name=$value" })

    private fun requestUris(values: List<String>) =
        listOf(queryUri(values), URI("/numbers/" + values.joinToString("/")))

    private fun assertInvalidParameter(name: String, input: String) {
        for (uri in requestUris(valuesWith(name, input))) {
            assertBadRequest(uri, name)
        }
    }

    private fun assertBadRequest(uri: URI, name: String) {
        val result = mvc.perform(get(uri)).andReturn()

        assertEquals(400, result.response.status, uri.toString())
        assertInstanceOf(MethodArgumentTypeMismatchException::class.java, result.resolvedException)
        val error = JSONObject(result.response.contentAsString)
        assertEquals("BAD_REQUEST", error.getString("code"))
        assertTrue(error.getString("message").contains(name), uri.toString())
    }

    @RestController
    private class IntegerController {
        @GetMapping("/numbers")
        fun query(
            @RequestParam number: Int,
            @RequestParam amount: Long,
            @RequestParam(required = false) optionalNumber: Int?,
            @RequestParam(required = false) optionalAmount: Long?,
        ) = Numbers(number, amount, optionalNumber, optionalAmount)

        @GetMapping("/numbers/{number}/{amount}/{optionalNumber}/{optionalAmount}")
        fun path(
            @PathVariable number: Int,
            @PathVariable amount: Long,
            @PathVariable optionalNumber: Int?,
            @PathVariable optionalAmount: Long?,
        ) = Numbers(number, amount, optionalNumber, optionalAmount)
    }

    private data class Numbers(
        val number: Int,
        val amount: Long,
        val optionalNumber: Int?,
        val optionalAmount: Long?,
    )
}
