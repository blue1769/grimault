package com.blustar.grimault.domain.ledger.dto

import com.blustar.grimault.domain.ledger.entity.TransactionType
import com.blustar.grimault.domain.ledger.entity.TransactionType.*
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.*
import org.openapitools.jackson.nullable.JsonNullable
import java.math.BigDecimal
import java.time.LocalDate

@Schema(description = "금융 거래 수정 요청")
data class UpdateTransactionRequest(
    @field:NotNull
    val date: JsonNullable<LocalDate> = JsonNullable.undefined(),

    @field:NotNull
    @field:Positive
    @field:Digits(integer = 13, fraction = 2)
    val amount: JsonNullable<BigDecimal> = JsonNullable.undefined(),

    @field:NotNull
    @field:Size(max = 255)
    @field:Pattern(
        regexp = VALID_TEXT_PATTERN,
        message = "Description must contain non-blank text without NUL characters",
    )
    val description: JsonNullable<String> = JsonNullable.undefined(),

    @field:NotNull
    @field:Positive
    val accountId: JsonNullable<Int> = JsonNullable.undefined(),

    @field:NotNull
    @field:Positive
    val categoryItemId: JsonNullable<Int> = JsonNullable.undefined(),

    @field:NotNull
    @field:Positive
    val sourceAccountId: JsonNullable<Int> = JsonNullable.undefined(),

    @field:NotNull
    @field:Positive
    val targetAccountId: JsonNullable<Int> = JsonNullable.undefined(),

    @field:Size(max = 100)
    @field:Pattern(regexp = VALID_TEXT_PATTERN)
    val merchant: JsonNullable<String> = JsonNullable.undefined(),

    @field:Size(max = 50)
    @field:Pattern(regexp = VALID_TEXT_PATTERN)
    val paymentMethod: JsonNullable<String> = JsonNullable.undefined(),

    @field:Pattern(regexp = VALID_TEXT_PATTERN)
    val tags: JsonNullable<String> = JsonNullable.undefined(),

    @field:NotNull
    val isWaste: JsonNullable<Boolean> = JsonNullable.undefined(),
) {

    fun hasOnlyAllowedFields(type: TransactionType): Boolean {
        when (type) {
            SPENDING -> {
                if (sourceAccountId.isPresent ||
                    targetAccountId.isPresent
                )
                    return false
            }

            INCOME_RECEIPT -> {
                if (sourceAccountId.isPresent ||
                    targetAccountId.isPresent ||
                    paymentMethod.isPresent ||
                    isWaste.isPresent
                )
                    return false
            }

            TRANSFER -> {
                if (accountId.isPresent ||
                    categoryItemId.isPresent ||
                    merchant.isPresent ||
                    paymentMethod.isPresent ||
                    isWaste.isPresent
                )
                    return false
            }

            REFUND -> {
                if (sourceAccountId.isPresent ||
                    targetAccountId.isPresent ||
                    paymentMethod.isPresent ||
                    isWaste.isPresent
                ) {
                    return false
                }
            }

            OPENING_BALANCE -> return false
        }

        return true
    }

}
