package com.blustar.grimault.global.pagination

object CursorSliceFactory {

    fun <T> create(
        results: List<T>,
        size: Int,
        cursorExtractor: (T) -> Cursor,
    ): CursorSlice<T> {
        require(size > 0) {
            "Page size must be positive."
        }

        val hasNext = results.size > size
        val content = results.take(size)

        return CursorSlice(
            content = content,
            nextCursor = if (hasNext) cursorExtractor(content.last()) else null,
        )
    }

}
