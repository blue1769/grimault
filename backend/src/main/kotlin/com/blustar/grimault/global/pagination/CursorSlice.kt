package com.blustar.grimault.global.pagination

import java.util.*

class CursorSlice<T>(
    content: List<T>,
    val nextCursor: Cursor?,
) {

    val content: List<T> =
        Collections.unmodifiableList(ArrayList(content))

    val hasNext: Boolean
        get() = nextCursor != null

    fun <R> map(transform: (T) -> R): CursorSlice<R> =
        CursorSlice(
            content = content.map(transform),
            nextCursor = nextCursor,
        )

}