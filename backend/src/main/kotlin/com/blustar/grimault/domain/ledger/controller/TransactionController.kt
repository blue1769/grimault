package com.blustar.grimault.domain.ledger.controller

import com.blustar.grimault.domain.ledger.dto.CreateTransactionRequest
import com.blustar.grimault.domain.ledger.dto.TransactionCursor
import com.blustar.grimault.domain.ledger.dto.TransactionResponse
import com.blustar.grimault.domain.ledger.dto.UpdateTransactionRequest
import com.blustar.grimault.domain.ledger.service.TransactionService
import com.blustar.grimault.global.error.ErrorCode
import com.blustar.grimault.global.error.GrimaultException
import com.blustar.grimault.global.pagination.CursorSlice
import com.blustar.grimault.global.pagination.web.CursorPaginated
import com.blustar.grimault.global.pagination.web.CursorRequest
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.data.domain.Sort
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*
import org.springframework.web.servlet.support.ServletUriComponentsBuilder
import java.time.LocalDate

@Tag(name = "Transaction", description = "금융 거래 관리")
@RestController
@RequestMapping("/transactions")
class TransactionController(
    private val service: TransactionService,
) {

    @Operation(summary = "금융 거래 목록 조회")
    @CursorPaginated(defaultSize = 250, maxSize = 250)
    @GetMapping
    fun findAll(
        @RequestParam startDate: LocalDate,
        @RequestParam endDate: LocalDate,
        @RequestParam(required = false) sort: String?,
        @RequestParam(required = false) types: List<String>?,
        @RequestParam(required = false) keyword: String?,
        @RequestParam(required = false) accountId: Int?,
        @RequestParam(required = false) categoryItemId: Int?,
        request: CursorRequest<TransactionCursor>,
    ): CursorSlice<TransactionResponse> {
        val direction = when (sort) {
            "asc", null -> Sort.Direction.ASC
            "desc" -> Sort.Direction.DESC
            else -> throw GrimaultException(
                ErrorCode.INVALID_TRANSACTION_SORT,
                "Invalid transaction sort direction: '$sort'",
            )
        }

        return service.findAll(
            startDate = startDate,
            endDate = endDate,
            direction = direction,
            size = request.size,
            types = types,
            keyword = keyword,
            accountId = accountId,
            categoryItemId = categoryItemId,
            cursor = request.cursor,
        )
    }

    @Operation(summary = "단일 금융 거래 조회")
    @GetMapping("/{id}")
    fun findById(@PathVariable id: Long): TransactionResponse {
        return service.findById(id)
    }

    @Operation(summary = "신규 금융 거래 작성")
    @PostMapping
    fun create(
        @Valid @RequestBody body: CreateTransactionRequest,
    ): ResponseEntity<TransactionResponse> {
        val transaction = service.create(body)

        val location = ServletUriComponentsBuilder
            .fromCurrentRequest()
            .path("/{id}")
            .buildAndExpand(transaction.id)
            .toUri()

        return ResponseEntity
            .created(location)
            .body(transaction)
    }

    @Operation(summary = "금융 거래 수정")
    @PatchMapping("/{id}")
    fun update(
        @PathVariable id: Long,
        @Valid @RequestBody body: UpdateTransactionRequest,
    ): TransactionResponse {
        return service.update(id, body)
    }

    @Operation(summary = "금융 거래 삭제")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    fun delete(@PathVariable id: Long) {
        service.delete(id)
    }

}
