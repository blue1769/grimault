package com.blustar.grimault.global.pagination

class CursorSlice<T>(
    val content: List<T>,
    val nextCursor: Cursor?,
) {

    val hasNext: Boolean
        get() = nextCursor != null

    fun <R> map(transform: (T) -> R): CursorSlice<R> =
        CursorSlice(
            content = content.map(transform),
            nextCursor = nextCursor,
        )

}