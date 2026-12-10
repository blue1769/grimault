package com.blustar.grimault.global.pagination

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.util.Base64

class CursorCodecTest {

    private val objectMapper = jacksonObjectMapper()
    private val codec = CursorCodec(objectMapper)

    @Test
    fun `커서를 인코딩한 토큰에서 원래 커서를 복원한다`() {
        // Arrange
        val cursor = TestCursor(42L, "가계부")

        // Act
        val decoded = codec.decode(codec.encode(cursor), TestCursor::class.java)

        // Assert
        assertEquals(cursor, decoded)
    }

    @Test
    fun `토큰의 JSON은 탐색 위치 속성의 값과 자료형을 보존한다`() {
        // Arrange
        val cursor = TestCursor(4_294_967_296L, "가계부")

        // Act
        val bytes = Base64.getUrlDecoder().decode(codec.encode(cursor))
        val json = objectMapper.readTree(bytes)

        // Assert
        assertTrue(json["id"].isIntegralNumber)
        assertEquals(cursor.id, json["id"].longValue())
        assertTrue(json["label"].isString)
        assertEquals(cursor.label, json["label"].asString())
    }

    @Test
    fun `커서 토큰은 패딩 없는 Base64URL 정규 형식으로 인코딩된다`() {
        // Arrange
        // 이 JSON은 표준 Base64의 +와 패딩이 생기는 바이트를 포함한다.
        val cursor = TestCursor(1L, ">")

        // Act
        val token = codec.encode(cursor)

        // Assert
        assertTrue(token.matches(Regex("[A-Za-z0-9_-]+")))
        assertEquals(Base64.getUrlEncoder().withoutPadding().encodeToString(objectMapper.writeValueAsBytes(cursor)), token)
    }

    @Test
    fun `Base64URL 문자가 아닌 문자를 포함한 토큰은 디코딩에 실패한다`() {
        // Arrange
        val token = "not+a/token!"

        // Act
        val decode = { codec.decode(token, TestCursor::class.java) }

        // Assert
        assertThrows<IllegalArgumentException> { decode() }
    }

    @Test
    fun `객체가 아닌 JSON 배열은 커서로 역직렬화할 수 없다`() {
        // Arrange
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString("[]".toByteArray())

        // Act
        val decode = { codec.decode(token, TestCursor::class.java) }

        // Assert
        assertThrows<IllegalArgumentException> { decode() }
    }

    @Test
    fun `지정된 커서의 속성 타입과 맞지 않는 JSON은 복원에 실패한다`() {
        // Arrange
        val json = """{"id":{"value":1},"label":"x"}"""
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray())

        // Act
        val decode = { codec.decode(token, TestCursor::class.java) }

        // Assert
        assertThrows<IllegalArgumentException> { decode() }
    }

    @Test
    fun `패딩이 포함된 토큰은 디코딩에 실패한다`() {
        // Arrange
        val json = """{"id":1,"label":"x"}"""
        val token = Base64.getUrlEncoder().encodeToString(json.toByteArray())

        // Act
        val decode = { codec.decode(token, TestCursor::class.java) }

        // Assert
        assertThrows<IllegalArgumentException> { decode() }
    }

    @Test
    fun `마지막 문자의 미사용 비트가 0이 아닌 Base64URL 토큰은 디코딩에 실패한다`() {
        // Arrange
        // 정규 토큰은 0으로 끝난다. 1로 바꿔도 디코딩된 바이트는 같다.
        val token = "eyJpZCI6MSwibGFiZWwiOiJ4In1"

        // Act
        val decode = { codec.decode(token, TestCursor::class.java) }

        // Assert
        assertThrows<IllegalArgumentException> { decode() }
    }

    @Test
    fun `UTF-16으로 인코딩한 커서 JSON은 디코딩에 실패한다`() {
        // Arrange
        val json = """{"id":1,"label":"x"}"""
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray(Charsets.UTF_16LE))

        // Act
        val decode = { codec.decode(token, TestCursor::class.java) }

        // Assert
        assertThrows<IllegalArgumentException> { decode() }
    }

    @Test
    fun `유효하지 않은 UTF-8 바이트를 포함한 커서 JSON은 디코딩에 실패한다`() {
        // Arrange
        val json = "{\"id\":1,\"label\":\"".toByteArray() +
            byteArrayOf(0xC3.toByte(), 0x28) + "\"}".toByteArray()
        val token = Base64.getUrlEncoder().withoutPadding().encodeToString(json)

        // Act
        val decode = { codec.decode(token, TestCursor::class.java) }

        // Assert
        assertThrows<IllegalArgumentException> { decode() }
    }

}
