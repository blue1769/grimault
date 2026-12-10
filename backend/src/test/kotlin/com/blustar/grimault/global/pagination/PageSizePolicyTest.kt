package com.blustar.grimault.global.pagination

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.junit.jupiter.api.assertThrows

class PageSizePolicyTest {

    @ParameterizedTest
    @CsvSource("1, 1", "10, 50")
    fun `기본값이 양수이고 최대값 이하이면 페이지 크기 정책을 생성한다`(defaultSize: Int, maxSize: Int) {
        // Act
        val policy = PageSizePolicy(defaultSize, maxSize)

        // Assert
        assertEquals(defaultSize, policy.defaultSize)
        assertEquals(maxSize, policy.maxSize)
    }

    @ParameterizedTest
    @CsvSource("0, 50", "-1, 50", "10, 9", "1, 0", "1, -1")
    fun `기본값이 양수가 아니거나 최대값을 초과하면 예외가 발생한다`(defaultSize: Int, maxSize: Int) {
        // Act
        val create = { PageSizePolicy(defaultSize, maxSize) }

        // Assert
        assertThrows<IllegalArgumentException> { create() }
    }

    @Test
    fun `페이지 크기를 지정하지 않으면 기본값을 적용한다`() {
        // Arrange
        val policy = PageSizePolicy(defaultSize = 10, maxSize = 50)

        // Act
        val resolved = policy.resolve(null)

        // Assert
        assertEquals(10, resolved)
    }

    @ParameterizedTest
    @ValueSource(ints = [1, 20, 50])
    fun `유효 범위 내 페이지 크기는 요청값을 그대로 적용한다`(requestedSize: Int) {
        // Arrange
        val policy = PageSizePolicy(defaultSize = 10, maxSize = 50)

        // Act
        val resolved = policy.resolve(requestedSize)

        // Assert
        assertEquals(requestedSize, resolved)
    }

    @Test
    fun `최대 페이지 크기를 초과하면 최대값을 적용한다`() {
        // Arrange
        val policy = PageSizePolicy(defaultSize = 10, maxSize = 50)

        // Act
        val resolved = policy.resolve(51)

        // Assert
        assertEquals(50, resolved)
    }

    @ParameterizedTest
    @ValueSource(ints = [0, -1])
    fun `요청한 페이지 크기가 0 이하이면 예외가 발생한다`(requestedSize: Int) {
        // Arrange
        val policy = PageSizePolicy(defaultSize = 10, maxSize = 50)

        // Act
        val resolve = { policy.resolve(requestedSize) }

        // Assert
        assertThrows<IllegalArgumentException> { resolve() }
    }

}
