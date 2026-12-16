package com.blustar.grimault.domain.ledger.repository

import com.blustar.grimault.domain.account.entity.Account
import com.blustar.grimault.domain.category.entity.Category
import com.blustar.grimault.domain.category.entity.CategoryItem
import com.blustar.grimault.domain.ledger.dto.TransactionCursor
import com.blustar.grimault.domain.ledger.entity.LedgerEntry
import com.blustar.grimault.domain.ledger.entity.Transaction
import com.blustar.grimault.domain.ledger.entity.TransactionType
import jakarta.persistence.EntityManager
import jakarta.persistence.PersistenceContext
import jakarta.persistence.criteria.JoinType
import jakarta.persistence.criteria.Root
import org.springframework.data.domain.Sort
import org.springframework.stereotype.Repository
import java.time.LocalDate

@Repository
class TransactionQueryRepository(
    @PersistenceContext private val entityManager: EntityManager,
) {

    fun findAll(
        startDate: LocalDate,
        endDate: LocalDate,
        direction: Sort.Direction,
        size: Int,
        types: List<TransactionType>,
        cursor: TransactionCursor?,
    ): List<Transaction> {
        val cb = entityManager.criteriaBuilder
        val query = cb.createQuery(Transaction::class.java)
        val root = query.from(Transaction::class.java)

        fetchAssociations(root)

        val date = root.get<LocalDate>("transactionDate")
        val id = root.get<Long>("id")
        val ascending = direction.isAscending

        val predicates = mutableListOf(cb.between(date, startDate, endDate))

        if (types.isNotEmpty()) {
            predicates += root.get<TransactionType>("type").`in`(types)
        }

        cursor?.let {
            val dateComparison = if (ascending) {
                cb.greaterThan(date, it.date)
            } else {
                cb.lessThan(date, it.date)
            }

            val idComparison = if (ascending) {
                cb.greaterThan(id, it.id)
            } else {
                cb.lessThan(id, it.id)
            }

            predicates += cb.or(
                dateComparison,
                cb.and(cb.equal(date, it.date), idComparison),
            )
        }

        val orders = if (ascending) {
            listOf(cb.asc(date), cb.asc(id))
        } else {
            listOf(cb.desc(date), cb.desc(id))
        }

        query.select(root)
            .where(*predicates.toTypedArray())
            .orderBy(orders)

        return entityManager
            .createQuery(query)
            .setMaxResults(size + 1)
            .resultList
    }

    private fun fetchAssociations(root: Root<Transaction>) {
        val entries = root.fetch<Transaction, LedgerEntry>("entries", JoinType.LEFT)
        entries.fetch<LedgerEntry, Account>("account", JoinType.LEFT)

        val categoryItem = entries.fetch<LedgerEntry, CategoryItem>("categoryItem", JoinType.LEFT)
        categoryItem.fetch<CategoryItem, Category>("category", JoinType.LEFT)
    }

}