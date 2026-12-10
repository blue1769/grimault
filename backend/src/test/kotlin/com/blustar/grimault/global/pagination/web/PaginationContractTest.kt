package com.blustar.grimault.global.pagination.web

import com.blustar.grimault.global.pagination.Cursor
import com.blustar.grimault.global.pagination.CursorSlice
import com.blustar.grimault.global.pagination.TestCursor
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments.arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.core.BridgeMethodResolver
import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.ModelAttribute
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping

internal class PaginationContractTest {
    @Test
    fun `유효한 계약으로 MVC를 초기화하면 기대 Cursor 타입이 등록된다`() {
        paginationContext(PageController::class.java).use { context ->
            context.refresh()

            val handler = context.getBean(RequestMappingHandlerMapping::class.java)
                .handlerMethods.values.single { it.method.name == "page" }
            assertEquals(
                TestCursor::class.java,
                context.getBean(PaginationContractValidator::class.java).getCursorType(handler.beanType, handler.method),
            )
        }
    }

    @ParameterizedTest(name = "{0}: {1}")
    @MethodSource("violations")
    fun `계약 위반이 있으면 문제가 있는 메서드와 위반 사유를 보고하며 초기화에 실패한다`(
        controller: Class<*>,
        reason: String,
    ) {
        paginationContext(controller).use { context ->
            val failure = assertThrows(RuntimeException::class.java) { context.refresh() }

            val contractFailure = generateSequence(failure as Throwable) { it.cause }
                .filterIsInstance<IllegalStateException>()
                .firstOrNull { it.message.orEmpty().contains(reason) }
            assertNotNull(contractFailure, failure.stackTraceToString())
            assertTrue(contractFailure!!.message.orEmpty().contains("${controller.name}.invalid("))
        }
    }

    @Test
    fun `상속한 동일 메서드의 기대 Cursor 타입을 Controller별로 조회한다`() {
        paginationContext(NumberedPageController::class.java, NamedPageController::class.java).use { context ->
            context.refresh()

            val handlers = context.getBean(RequestMappingHandlerMapping::class.java).handlerMethods.values
            val numbered = handlers.single { it.beanType == NumberedPageController::class.java }
            val named = handlers.single { it.beanType == NamedPageController::class.java }
            val validator = context.getBean(PaginationContractValidator::class.java)
            assertEquals(numbered.method, named.method)
            assertEquals(TestCursor::class.java, validator.getCursorType(numbered.beanType, numbered.method))
            assertEquals(NamedCursor::class.java, validator.getCursorType(named.beanType, named.method))
        }
    }

    @Test
    fun `MVC에 브리지가 등록되면 브리지 해소가 적용된 메서드로 기대 Cursor 타입을 조회한다`() {
        paginationContext(BridgePageController::class.java).use { context ->
            context.refresh()

            val handler = context.getBean(RequestMappingHandlerMapping::class.java)
                .handlerMethods.values.single { it.beanType == BridgePageController::class.java }
            assertTrue(handler.method.isBridge, handler.method.toString())
            val bridged = BridgeMethodResolver.findBridgedMethod(handler.method)
            assertFalse(bridged.isBridge)
            assertEquals(
                BridgePageController.BridgeCursor::class.java,
                context.getBean(PaginationContractValidator::class.java).getCursorType(handler.beanType, bridged),
            )
        }
    }

    companion object {
        @JvmStatic
        fun violations() = listOf(
            arguments(ZeroDefault::class.java, "Invalid page size policy"),
            arguments(MaxBelowDefault::class.java, "Invalid page size policy"),
            arguments(MissingRequest::class.java, "exactly one CursorRequest"),
            arguments(DuplicateRequests::class.java, "exactly one CursorRequest"),
            arguments(WrongReturn::class.java, "must return CursorSlice"),
            arguments(InterfaceCursor::class.java, "Cannot resolve a concrete Cursor type"),
            arguments(UnspecifiedCursor::class.java, "Cannot resolve a concrete Cursor type"),
            arguments(MissingInputAnnotation::class.java, "Missing @CursorPaginated"),
            arguments(MissingOutputAnnotation::class.java, "Missing @CursorPaginated"),
            arguments(BodyArgument::class.java, "must use CursorArgumentResolver"),
            arguments(ModelArgument::class.java, "must use CursorArgumentResolver"),
            arguments(MissingResponseBody::class.java, "must use HTTP response body processing"),
            arguments(ModelReturn::class.java, "must use HTTP response body processing"),
            arguments(GenericCursorEndpoint::class.java, "Generic Cursor types are not supported"),
        )
    }

    @RestController
    class ZeroDefault {
        @GetMapping("/invalid")
        @CursorPaginated(defaultSize = 0, maxSize = 5)
        fun invalid(request: CursorRequest<TestCursor>): CursorSlice<Int> = unused()
    }

    @RestController
    class MaxBelowDefault {
        @GetMapping("/invalid")
        @CursorPaginated(defaultSize = 3, maxSize = 2)
        fun invalid(request: CursorRequest<TestCursor>): CursorSlice<Int> = unused()
    }

    @RestController
    class MissingRequest {
        @GetMapping("/invalid")
        @CursorPaginated(defaultSize = 3, maxSize = 5)
        fun invalid(): CursorSlice<Int> = unused()
    }

    @RestController
    class DuplicateRequests {
        @GetMapping("/invalid")
        @CursorPaginated(defaultSize = 3, maxSize = 5)
        fun invalid(first: CursorRequest<TestCursor>, second: CursorRequest<TestCursor>): CursorSlice<Int> = unused()
    }

    @RestController
    class WrongReturn {
        @GetMapping("/invalid")
        @CursorPaginated(defaultSize = 3, maxSize = 5)
        fun invalid(request: CursorRequest<TestCursor>): String = unused()
    }

    @RestController
    class InterfaceCursor {
        @GetMapping("/invalid")
        @CursorPaginated(defaultSize = 3, maxSize = 5)
        fun invalid(request: CursorRequest<Cursor>): CursorSlice<Int> = unused()
    }

    @RestController
    class UnspecifiedCursor {
        @GetMapping("/invalid")
        @CursorPaginated(defaultSize = 3, maxSize = 5)
        fun invalid(request: CursorRequest<*>): CursorSlice<Int> = unused()
    }

    @RestController
    class MissingInputAnnotation {
        @GetMapping("/invalid")
        fun invalid(request: CursorRequest<TestCursor>): String = unused()
    }

    @RestController
    class MissingOutputAnnotation {
        @GetMapping("/invalid")
        fun invalid(): CursorSlice<Int> = unused()
    }

    @RestController
    class BodyArgument {
        @GetMapping("/invalid")
        @CursorPaginated(defaultSize = 3, maxSize = 5)
        fun invalid(@RequestBody request: CursorRequest<TestCursor>): CursorSlice<Int> = unused()
    }

    @RestController
    class ModelArgument {
        @GetMapping("/invalid")
        @CursorPaginated(defaultSize = 3, maxSize = 5)
        fun invalid(@ModelAttribute request: CursorRequest<TestCursor>): CursorSlice<Int> = unused()
    }

    @Controller
    class MissingResponseBody {
        @GetMapping("/invalid")
        @CursorPaginated(defaultSize = 3, maxSize = 5)
        fun invalid(request: CursorRequest<TestCursor>): CursorSlice<Int> = unused()
    }

    @RestController
    class ModelReturn {
        @GetMapping("/invalid")
        @ModelAttribute
        @CursorPaginated(defaultSize = 3, maxSize = 5)
        fun invalid(request: CursorRequest<TestCursor>): CursorSlice<Int> = unused()
    }

    data class GenericCursor<T>(val value: T) : Cursor

    @RestController
    class GenericCursorEndpoint {
        @GetMapping("/invalid")
        @CursorPaginated(defaultSize = 3, maxSize = 5)
        fun invalid(request: CursorRequest<GenericCursor<String>>): CursorSlice<Int> = unused()
    }
}

private fun unused(): Nothing = error("Contract validation must fail before request handling")

