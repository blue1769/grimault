package com.blustar.grimault.domain.ledger.controller

import com.blustar.grimault.domain.ledger.dto.CreateTransactionRequest
import com.blustar.grimault.domain.ledger.dto.TransactionResponse
import com.blustar.grimault.domain.ledger.dto.UpdateTransactionRequest
import com.blustar.grimault.domain.ledger.service.TransactionService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*
import org.springframework.web.servlet.support.ServletUriComponentsBuilder

@Tag(name = "Transaction", description = "금융 거래 관리")
@RestController
@RequestMapping("/transactions")
class TransactionController(
    private val service: TransactionService,
) {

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
