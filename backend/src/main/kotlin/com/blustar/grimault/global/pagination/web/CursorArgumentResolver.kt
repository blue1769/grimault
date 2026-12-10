package com.blustar.grimault.global.pagination.web

import com.blustar.grimault.global.pagination.CursorCodec
import com.blustar.grimault.global.pagination.PageSizePolicy
import jakarta.servlet.http.HttpServletRequest
import org.springframework.core.MethodParameter
import org.springframework.web.bind.support.WebDataBinderFactory
import org.springframework.web.context.request.NativeWebRequest
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.method.support.HandlerMethodArgumentResolver
import org.springframework.web.method.support.ModelAndViewContainer
import java.net.URLDecoder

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
        val cursorType = validator.getCursorType(parameter.containingClass, method)
        val policy = PageSizePolicy(annotation.defaultSize, annotation.maxSize)

        val request = checkNotNull(webRequest.getNativeRequest(HttpServletRequest::class.java))

        val rawSize = getSingleQueryParameter(request.queryString, "size", parameter)
        val rawCursor = getSingleQueryParameter(request.queryString, "cursor", parameter)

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

    private fun getSingleQueryParameter(
        queryString: String?,
        name: String,
        parameter: MethodParameter,
    ): String? {
        val values = queryString
            ?.split('&')
            .orEmpty()
            .mapNotNull { entry ->
                val decodedName = try {
                    URLDecoder.decode(entry.substringBefore('='), Charsets.UTF_8)
                } catch (_: IllegalArgumentException) {
                    return@mapNotNull null
                }

                if (decodedName != name) {
                    return@mapNotNull null
                }

                val rawValue = entry.substringAfter('=', "")

                try {
                    URLDecoder.decode(rawValue, Charsets.UTF_8)
                } catch (exception: IllegalArgumentException) {
                    throw MethodArgumentTypeMismatchException(rawValue, String::class.java, name, parameter, exception)
                }
            }

        if (values.isEmpty()) {
            return null
        }

        if (values.size != 1) {
            throw MethodArgumentTypeMismatchException(values, String::class.java, name, parameter, null)
        }

        return values.single()
    }

}