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
import jakarta.persistence.criteria.*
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
        keyword: String?,
        accountId: Int?,
        categoryItemId: Int?,
        cursor: TransactionCursor?,
    ): List<Transaction> {
        val cb = entityManager.criteriaBuilder
        val query = cb.createQuery(Transaction::class.java)
        val root = query.from(Transaction::class.java)

        fetchAssociations(root)

        val date = root.get<LocalDate>("transactionDate")
        val id = root.get<Long>("id")
        val ascending = direction.isAscending

        val predicates = buildList {
            add(cb.between(date, startDate, endDate))

            if (types.isNotEmpty()) {
                add(root.get<TransactionType>("type").`in`(types))
            }

            accountPredicate(cb, query, root, accountId)?.let { add(it) }
            categoryItemPredicate(cb, query, root, categoryItemId)?.let { add(it) }
            keywordPredicate(cb, root, keyword)?.let { add(it) }
            cursorPredicate(cb, root, cursor, direction)?.let { add(it) }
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

    private fun accountPredicate(
        cb: CriteriaBuilder,
        query: CriteriaQuery<*>,
        root: Root<Transaction>,
        accountId: Int?,
    ): Predicate? {
        if (accountId == null) return null

        val subquery = query.subquery(Long::class.javaObjectType)
        val entry = subquery.from(LedgerEntry::class.java)

        subquery
            .select(entry.get("id"))
            .where(
                cb.equal(entry.get<Transaction>("transaction"), root),
                cb.equal(entry.get<Account>("account").get<Int>("id"), accountId),
            )

        return cb.exists(subquery)
    }

    private fun categoryItemPredicate(
        cb: CriteriaBuilder,
        query: CriteriaQuery<*>,
        root: Root<Transaction>,
        categoryItemId: Int?,
    ): Predicate? {
        if (categoryItemId == null) return null

        val subquery = query.subquery(Long::class.javaObjectType)
        val entry = subquery.from(LedgerEntry::class.java)

        subquery
            .select(entry.get("id"))
            .where(
                cb.equal(entry.get<Transaction>("transaction"), root),
                cb.equal(entry.get<CategoryItem>("categoryItem").get<Int>("id"), categoryItemId),
            )

        return cb.exists(subquery)
    }

    private fun keywordPredicate(
        cb: CriteriaBuilder,
        root: Root<Transaction>,
        keyword: String?,
    ): Predicate? {
        if (keyword.isNullOrBlank()) return null

        val escaped = keyword.trim().lowercase()
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")

        val pattern = "%$escaped%"

        return cb.or(
            cb.like(cb.lower(root.get("merchant")), pattern, '\\'),
            cb.like(cb.lower(root.get("description")), pattern, '\\'),
            cb.like(cb.lower(root.get("tags")), pattern, '\\'),
        )
    }

    private fun cursorPredicate(
        cb: CriteriaBuilder,
        root: Root<Transaction>,
        cursor: TransactionCursor?,
        direction: Sort.Direction,
    ): Predicate? {
        if (cursor == null) return null

        val date = root.get<LocalDate>("transactionDate")
        val id = root.get<Long>("id")
        val ascending = direction.isAscending

        val dateComparison = if (ascending) {
            cb.greaterThan(date, cursor.date)
        } else {
            cb.lessThan(date, cursor.date)
        }

        val idComparison = if (ascending) {
            cb.greaterThan(id, cursor.id)
        } else {
            cb.lessThan(id, cursor.id)
        }

        return cb.or(
            dateComparison,
            cb.and(cb.equal(date, cursor.date), idComparison),
        )
    }

}