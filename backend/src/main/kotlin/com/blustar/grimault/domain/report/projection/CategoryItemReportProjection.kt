package com.blustar.grimault.domain.report.projection

import java.math.BigDecimal

interface CategoryItemReportProjection {
    val categoryId: Int
    val categoryName: String
    val categorySortOrder: Int
    val categoryItemId: Int
    val categoryItemName: String
    val categoryItemSortOrder: Int
    val amount: BigDecimal
}
