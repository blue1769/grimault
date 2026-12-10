package com.blustar.grimault.global.pagination.web

import com.blustar.grimault.global.pagination.Cursor

data class CursorRequest<C : Cursor>(
    val size: Int,
    val cursor: C?,
)
