package com.blustar.grimault.global.pagination.web

@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class CursorPaginated(
    val defaultSize: Int,
    val maxSize: Int,
)
