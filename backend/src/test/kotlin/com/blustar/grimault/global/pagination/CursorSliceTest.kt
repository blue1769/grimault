package com.blustar.grimault.global.pagination

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class CursorSliceTest {

    @Test
    fun `다음 커서가 있으면 다음 페이지가 존재한다`() {
        // Arrange
        val cursor = TestCursor(1L, "첫 항목")

        // Act
        val slice = CursorSlice(emptyList<TestContent>(), cursor)

        // Assert
        assertTrue(slice.hasNext)
    }

    @Test
    fun `다음 커서가 없으면 다음 페이지가 존재하지 않는다`() {
        // Act
        val slice = CursorSlice(emptyList<TestContent>(), nextCursor = null)

        // Assert
        assertFalse(slice.hasNext)
    }

    @Test
    fun `map은 콘텐츠를 다른 타입으로 변환한다`() {
        // Arrange
        val slice = CursorSlice(listOf(TestContent(1L, "첫 항목")), nextCursor = null)

        // Act
        val mapped = slice.map { it.label }

        // Assert
        assertEquals(listOf("첫 항목"), mapped.content)
    }

    @Test
    fun `map은 콘텐츠 순서와 건수를 유지한다`() {
        // Arrange
        val content = listOf(TestContent(2L, "둘"), TestContent(1L, "하나"), TestContent(3L, "셋"))
        val slice = CursorSlice(content, nextCursor = null)

        // Act
        val mapped = slice.map { it.id }

        // Assert
        assertEquals(content.size, mapped.content.size)
        assertEquals(listOf(2L, 1L, 3L), mapped.content)
    }

    @Test
    fun `map 이후에도 다음 커서와 다음 페이지 여부가 유지된다`() {
        // Arrange
        val cursor = TestCursor(1L, "첫 항목")
        val slice = CursorSlice(listOf(TestContent(1L, "첫 항목")), cursor)

        // Act
        val mapped = slice.map { it.label }

        // Assert
        assertSame(cursor, mapped.nextCursor)
        assertTrue(mapped.hasNext)
    }

    @Test
    fun `생성 후 원본 리스트를 변경해도 슬라이스 콘텐츠는 유지된다`() {
        // Arrange
        val item = TestContent(1L, "첫 항목")
        val source = mutableListOf(item)
        val slice = CursorSlice(source, nextCursor = null)

        // Act
        source.clear()

        // Assert
        assertEquals(listOf(item), slice.content)
    }

    @Test
    fun `외부에서 슬라이스 콘텐츠 목록을 변경할 수 없다`() {
        // Arrange
        val item = TestContent(1L, "첫 항목")
        val slice = CursorSlice(listOf(item), nextCursor = null)
        val content = slice.content as MutableList<TestContent>

        // Act
        val clear = { content.clear() }

        // Assert
        assertThrows<UnsupportedOperationException> { clear() }
        assertEquals(listOf(item), slice.content)
    }

}
