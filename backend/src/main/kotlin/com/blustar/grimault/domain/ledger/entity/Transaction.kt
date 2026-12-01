package com.blustar.grimault.domain.ledger.entity

import jakarta.persistence.*
import java.time.LocalDate
import java.time.OffsetDateTime

@Entity
@Table(name = "transaction")
class Transaction(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long? = null,

    transactionDate: LocalDate,

    @Column(name = "type")
    @Enumerated(EnumType.STRING)
    val type: TransactionType,

    merchant: String? = null,

    description: String,

    paymentMethod: String? = null,

    tags: String? = null,

    isWaste: Boolean = false,

    @Column(name = "created_at")
    val createdAt: OffsetDateTime = OffsetDateTime.now(),

    @OneToMany(
        mappedBy = "transaction",
        cascade = [CascadeType.ALL],
        orphanRemoval = true
    )
    val entries: MutableList<LedgerEntry> = mutableListOf(),
) {

    @get:Transient
    val debit: LedgerEntry
        get() = entries.single { it.amount.signum() > 0 }

    @get:Transient
    val credit: LedgerEntry
        get() = entries.single { it.amount.signum() < 0 }

    @Column(name = "transaction_date")
    var transactionDate: LocalDate = transactionDate
        protected set

    @Column(name = "merchant")
    var merchant: String? = merchant
        protected set

    @Column(name = "description")
    var description: String = description
        protected set

    @Column(name = "payment_method")
    var paymentMethod: String? = paymentMethod
        protected set

    @Column(name = "tags")
    var tags: String? = tags
        protected set

    @Column(name = "is_waste")
    var isWaste: Boolean = isWaste
        protected set

    fun updateDetails(
        transactionDate: LocalDate,
        merchant: String?,
        description: String,
        paymentMethod: String?,
        tags: String?,
        isWaste: Boolean,
    ) {
        this.transactionDate = transactionDate
        this.merchant = merchant
        this.description = description
        this.paymentMethod = paymentMethod
        this.tags = tags
        this.isWaste = isWaste
    }

    fun replaceEntries(entries: List<LedgerEntry>) {
        this.entries.clear()
        this.entries.addAll(entries)
    }

}
