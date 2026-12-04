package com.blustar.grimault.domain.account.repository

import com.blustar.grimault.domain.account.entity.Account
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.JpaSpecificationExecutor
import org.springframework.data.jpa.repository.Query

interface AccountRepository : JpaRepository<Account, Int>, JpaSpecificationExecutor<Account> {

    @Query("SELECT a FROM Account a WHERE a.subtype = CAPITAL")
    fun findCapitalAccount(): Account?

}
