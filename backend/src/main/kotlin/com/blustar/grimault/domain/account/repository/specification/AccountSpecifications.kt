package com.blustar.grimault.domain.account.repository.specification

import com.blustar.grimault.domain.account.entity.Account
import com.blustar.grimault.domain.account.entity.AccountSubtype
import org.springframework.data.jpa.domain.Specification

object AccountSpecifications {

    fun excludeCapital(): Specification<Account> =
        Specification { root, _, _ ->
            root.get<AccountSubtype>("subtype").notEqualTo(AccountSubtype.CAPITAL)
        }

    fun isActive(isActive: Boolean?): Specification<Account> =
        Specification { root, _, cb ->
            if (isActive == null) {
                cb.conjunction()
            } else {
                cb.equal(
                    root.get<Boolean>("isActive"),
                    isActive
                )
            }
        }

    fun subtypesIn(subtypes: List<AccountSubtype>): Specification<Account> =
        Specification { root, _, cb ->
            if (subtypes.isEmpty()) {
                cb.conjunction()
            } else {
                root.get<AccountSubtype>("subtype").`in`(subtypes)
            }
        }

}