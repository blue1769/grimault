package com.blustar.grimault.global.pagination.web

import com.blustar.grimault.global.pagination.Cursor
import com.blustar.grimault.global.pagination.CursorSlice
import com.blustar.grimault.global.pagination.PageSizePolicy
import org.springframework.beans.factory.SmartInitializingSingleton
import org.springframework.core.ResolvableType
import org.springframework.core.annotation.AnnotatedElementUtils
import org.springframework.web.bind.annotation.ResponseStatus
import org.springframework.web.method.HandlerMethod
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping
import org.springframework.web.servlet.mvc.method.annotation.RequestResponseBodyMethodProcessor
import java.lang.reflect.Method
import java.lang.reflect.Modifier

class PaginationContractValidator(
    private val handlerMapping: RequestMappingHandlerMapping,
    private val handlerAdapter: RequestMappingHandlerAdapter,
) : SmartInitializingSingleton {

    private val cursorTypes = mutableMapOf<Method, Class<out Cursor>>()

    override fun afterSingletonsInstantiated() {
        handlerMapping.handlerMethods.values.forEach(::validate)
    }

    fun getCursorType(method: Method): Class<out Cursor> {
        return checkNotNull(cursorTypes[method]) {
            "No cursor type registered for $method."
        }
    }

    private fun validate(handler: HandlerMethod) {
        val method = handler.method
        val annotation = handler.getMethodAnnotation(CursorPaginated::class.java)
        val cursorRequestParameters = handler.methodParameters.filter {
            it.parameterType == CursorRequest::class.java
        }
        val returnsSlice = method.returnType == CursorSlice::class.java

        if (annotation == null) {
            check(cursorRequestParameters.isEmpty() && !returnsSlice) {
                "Missing @CursorPaginated on $method."
            }

            return
        }

        check(cursorRequestParameters.size == 1) {
            "$method must declare exactly one CursorRequest parameter."
        }

        val cursorRequestParameter = cursorRequestParameters.single()

        val selectedResolver = checkNotNull(handlerAdapter.argumentResolvers)
            .firstOrNull { it.supportsParameter(cursorRequestParameter) }

        check(selectedResolver is CursorArgumentResolver) {
            "$method must use CursorArgumentResolver."
        }

        check(returnsSlice) {
            "$method must return CursorSlice."
        }

        val selectedHandler = checkNotNull(handlerAdapter.returnValueHandlers)
            .firstOrNull { it.supportsReturnType(handler.returnType) }

        check(selectedHandler is RequestResponseBodyMethodProcessor) {
            "$method must use HTTP response body processing."
        }

        val responseStatus = handler.getMethodAnnotation(ResponseStatus::class.java)
            ?: AnnotatedElementUtils.findMergedAnnotation(handler.beanType, ResponseStatus::class.java)

        check(responseStatus?.reason.isNullOrBlank()) {
            "$method must not declare @ResponseStatus with a reason."
        }

        try {
            PageSizePolicy(annotation.defaultSize, annotation.maxSize)
        } catch (exception: IllegalArgumentException) {
            throw IllegalStateException("Invalid page size policy on $method", exception)
        }

        val requestType = ResolvableType.forMethodParameter(cursorRequestParameter)
        val cursorType = requestType.getGeneric(0).resolve()

        check(
            !requestType.hasUnresolvableGenerics() &&
                    cursorType != null &&
                    Cursor::class.java.isAssignableFrom(cursorType) &&
                    !cursorType.isInterface &&
                    !Modifier.isAbstract(cursorType.modifiers)
        ) {
            "Cannot resolve a concrete Cursor type on $method."
        }

        check(cursorType.typeParameters.isEmpty()) {
            "Generic Cursor types are not supported on $method."
        }

        cursorTypes[method] = cursorType.asSubclass(Cursor::class.java)
    }

}
