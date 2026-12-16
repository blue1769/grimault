package com.blustar.grimault.global.error

import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatus.BAD_REQUEST
import org.springframework.http.HttpStatus.CONFLICT
import org.springframework.http.HttpStatus.NOT_FOUND

enum class ErrorCode(
    val status: HttpStatus,
    val message: String,
) {

    // Account
    ACCOUNT_NOT_FOUND(NOT_FOUND, "Account not found"),
    INACTIVE_ACCOUNT_UPDATE(BAD_REQUEST, "Inactive account update"),
    INVALID_ACCOUNT_KIND(BAD_REQUEST, "Invalid account kind"),
    INVALID_ACCOUNT_UPDATE(BAD_REQUEST, "Invalid account update"),

    // Category
    CATEGORY_NOT_FOUND(NOT_FOUND, "Category not found"),
    CATEGORY_ITEM_NOT_FOUND(NOT_FOUND, "Category item not found"),
    CATEGORY_ITEM_UPDATE_CONFLICT(CONFLICT, "Category item changed concurrently"),
    INVALID_CATEGORY_ITEM_MOVE(BAD_REQUEST, "Invalid category item moving"),
    INVALID_CATEGORY_ORDER(BAD_REQUEST, "Invalid category ordering"),
    INVALID_CATEGORY_TYPE(BAD_REQUEST, "Invalid category type"),

    // Transaction
    INVALID_TRANSACTION_ACCOUNT(BAD_REQUEST, "Invalid transaction account"),
    INVALID_TRANSACTION_CATEGORY(BAD_REQUEST, "Invalid transaction category"),
    INVALID_TRANSACTION_CURSOR(BAD_REQUEST, "Invalid transaction cursor"),
    INVALID_TRANSACTION_DATE_RANGE(BAD_REQUEST, "Invalid transaction date range"),
    INVALID_TRANSACTION_SORT(BAD_REQUEST, "Invalid transaction sort direction"),
    INVALID_TRANSACTION_TYPE(BAD_REQUEST, "Invalid transaction type"),
    INVALID_TRANSACTION_UPDATE(BAD_REQUEST, "Invalid transaction update request"),
    OPENING_BALANCE_DELETION_NOT_ALLOWED(BAD_REQUEST, "Opening balance transactions cannot be deleted"),
    OPENING_BALANCE_MODIFICATION_NOT_ALLOWED(BAD_REQUEST, "Opening balance transactions cannot be modified"),
    TRANSACTION_NOT_FOUND(NOT_FOUND, "Transaction not found"),
    TRANSACTION_UPDATE_FIELD_NOT_ALLOWED(BAD_REQUEST, "Request contains fields not allowed for this transaction type"),

}