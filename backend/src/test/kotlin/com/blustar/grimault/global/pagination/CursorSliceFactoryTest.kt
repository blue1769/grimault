package com.blustar.grimault.global.pagination

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.junit.jupiter.api.assertThrows

class CursorSliceFactoryTest {

    @Test
    fun `조회 결과가 없으면 빈 페이지를 반환한다`() {
        // Arrange
        val results = emptyList<TestContent>()
        val size = 2

        // Act
        val slice = CursorSliceFactory.create(results, size) { TestCursor(it.id, it.label) }

        // Assert
        assertEquals(results, slice.content)
        assertNull(slice.nextCursor)
        assertFalse(slice.hasNext)
    }

    @Test
    fun `조회 결과가 페이지 크기보다 작으면 모든 결과를 반환한다`() {
        // Arrange
        val results = listOf(TestContent(1L, "하나"))
        val size = 2

        // Act
        val slice = CursorSliceFactory.create(results, size) { TestCursor(it.id, it.label) }

        // Assert
        assertEquals(results, slice.content)
        assertNull(slice.nextCursor)
        assertFalse(slice.hasNext)
    }

    @Test
    fun `조회 결과가 페이지 크기와 같으면 모든 결과를 반환한다`() {
        // Arrange
        val results = listOf(TestContent(1L, "하나"), TestContent(2L, "둘"))
        val size = 2

        // Act
        val slice = CursorSliceFactory.create(results, size) { TestCursor(it.id, it.label) }

        // Assert
        assertEquals(results, slice.content)
        assertNull(slice.nextCursor)
        assertFalse(slice.hasNext)
    }

    @Test
    fun `조회 결과가 페이지 크기를 초과하면 페이지 크기만큼 반환하고 다음 페이지가 존재한다`() {
        // Arrange
        val first = TestContent(1L, "하나")
        val second = TestContent(2L, "둘")
        val results = listOf(first, second, TestContent(3L, "셋"))
        val size = 2

        // Act
        val slice = CursorSliceFactory.create(results, size) { TestCursor(it.id, it.label) }

        // Assert
        assertEquals(listOf(first, second), slice.content)
        assertTrue(slice.hasNext)
    }

    @Test
    fun `다음 커서는 마지막 반환 객체에서 한 번 추출한다`() {
        // Arrange
        val lastReturned = TestContent(2L, "둘")
        val results = listOf(TestContent(1L, "하나"), lastReturned, TestContent(3L, "셋"))
        val extractedFrom = mutableListOf<TestContent>()

        // Act
        val slice = CursorSliceFactory.create(results, size = 2) {
            extractedFrom.add(it)
            TestCursor(it.id, it.label)
        }

        // Assert
        assertEquals(listOf(lastReturned), extractedFrom)
        assertEquals(TestCursor(lastReturned.id, lastReturned.label), slice.nextCursor)
    }

    @ParameterizedTest
    @ValueSource(ints = [0, 1, 2])
    fun `다음 페이지가 없으면 커서 추출 함수를 호출하지 않는다`(resultCount: Int) {
        // Arrange
        val size = 2
        val results = List(resultCount) { TestContent(it.toLong(), "항목") }
        val extractedFrom = mutableListOf<TestContent>()

        // Act
        CursorSliceFactory.create(results, size) {
            extractedFrom.add(it)
            TestCursor(it.id, it.label)
        }

        // Assert
        assertTrue(extractedFrom.isEmpty())
    }

    @ParameterizedTest
    @ValueSource(ints = [0, -1])
    fun `페이지 크기가 양수가 아니면 예외가 발생한다`(size: Int) {
        // Arrange
        val results = listOf(TestContent(1L, "하나"))

        // Act
        val create = { CursorSliceFactory.create(results, size) { TestCursor(it.id, it.label) } }

        // Assert
        assertThrows<IllegalArgumentException> { create() }
    }

}
