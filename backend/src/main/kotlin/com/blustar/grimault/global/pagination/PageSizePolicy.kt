package com.blustar.grimault.global.pagination

class PageSizePolicy(
    val defaultSize: Int,
    val maxSize: Int,
) {

    init {
        require(defaultSize > 0) {
            "Default page size must be positive."
        }

        require(maxSize >= defaultSize) {
            "Maximum page size must be greater than or equal to default page size."
        }
    }

    fun resolve(requestedSize: Int?): Int {
        val size = requestedSize ?: defaultSize

        require(size > 0) {
            "Requested page size must be positive."
        }

        return size.coerceAtMost(maxSize)
    }

}
