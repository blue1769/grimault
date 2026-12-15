package com.blustar.grimault.domain.category.repository.specification

import com.blustar.grimault.domain.category.entity.Category
import com.blustar.grimault.domain.category.entity.CategoryType
import org.springframework.data.jpa.domain.Specification

object CategorySpecifications {

    fun equalType(type: CategoryType?): Specification<Category> =
        Specification { root, _, cb ->
            if (type == null) {
                cb.conjunction()
            } else {
                cb.equal(root.get<Category>("type"), type)
            }
        }

    fun filterSelectable(selectableOnly: Boolean): Specification<Category> =
        Specification { root, _, cb ->
            if (selectableOnly) {
                cb.isTrue(root.get("isActive"))
            } else {
                cb.conjunction()
            }
        }

}