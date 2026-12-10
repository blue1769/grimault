package com.blustar.grimault.global.pagination.web

import com.blustar.grimault.global.pagination.CursorCodec
import com.blustar.grimault.global.pagination.PageSizePolicy
import org.springframework.core.MethodParameter
import org.springframework.web.bind.support.WebDataBinderFactory
import org.springframework.web.context.request.NativeWebRequest
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.method.support.HandlerMethodArgumentResolver
import org.springframework.web.method.support.ModelAndViewContainer

class CursorArgumentResolver(
    private val codec: CursorCodec,
    private val validator: PaginationContractValidator,
) : HandlerMethodArgumentResolver {

    override fun supportsParameter(parameter: MethodParameter): Boolean {
        return parameter.parameterType == CursorRequest::class.java &&
                parameter.hasMethodAnnotation(CursorPaginated::class.java)
    }

    override fun resolveArgument(
        parameter: MethodParameter,
        mavContainer: ModelAndViewContainer?,
        webRequest: NativeWebRequest,
        binderFactory: WebDataBinderFactory?,
    ): CursorRequest<*> {
        val annotation = checkNotNull(parameter.getMethodAnnotation(CursorPaginated::class.java))
        val method = checkNotNull(parameter.method)
        val cursorType = validator.getCursorType(method)
        val policy = PageSizePolicy(annotation.defaultSize, annotation.maxSize)

        val rawSize = getSingleParameter(webRequest, "size", parameter)
        val rawCursor = getSingleParameter(webRequest, "cursor", parameter)

        val size = try {
            policy.resolve(rawSize?.toInt())
        } catch (exception: IllegalArgumentException) {
            throw MethodArgumentTypeMismatchException(rawSize, Int::class.java, "size", parameter, exception)
        }

        val cursor = rawCursor?.let {
            try {
                codec.decode(it, cursorType)
            } catch (exception: IllegalArgumentException) {
                throw MethodArgumentTypeMismatchException(it, cursorType, "cursor", parameter, exception)
            }
        }

        return CursorRequest(size, cursor)
    }

    private fun getSingleParameter(
        webRequest: NativeWebRequest,
        name: String,
        parameter: MethodParameter,
    ): String? {
        val values = webRequest.getParameterValues(name)
            ?: return null

        if (values.size != 1) {
            throw MethodArgumentTypeMismatchException(values, String::class.java, name, parameter, null)
        }

        return values.single()
    }

}