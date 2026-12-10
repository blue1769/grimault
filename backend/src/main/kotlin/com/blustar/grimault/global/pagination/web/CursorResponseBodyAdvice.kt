package com.blustar.grimault.global.pagination.web

import com.blustar.grimault.global.pagination.CursorCodec
import com.blustar.grimault.global.pagination.CursorSlice
import org.springframework.core.MethodParameter
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.http.converter.HttpMessageConverter
import org.springframework.http.server.ServerHttpRequest
import org.springframework.http.server.ServerHttpResponse
import org.springframework.web.bind.annotation.ControllerAdvice
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice
import java.net.URI
import java.net.URLDecoder

@ControllerAdvice
class CursorResponseBodyAdvice(
    private val codec: CursorCodec,
    private val validator: PaginationContractValidator,
) : ResponseBodyAdvice<Any> {

    override fun supports(
        returnType: MethodParameter,
        converterType: Class<out HttpMessageConverter<*>>,
    ): Boolean {
        return returnType.parameterType == CursorSlice::class.java &&
                returnType.hasMethodAnnotation(CursorPaginated::class.java)
    }

    override fun beforeBodyWrite(
        body: Any?,
        returnType: MethodParameter,
        selectedContentType: MediaType,
        selectedConverterType: Class<out HttpMessageConverter<*>>,
        request: ServerHttpRequest,
        response: ServerHttpResponse,
    ): Any? {
        check(body is CursorSlice<*>) {
            "Expected CursorSlice response from ${returnType.method}."
        }

        body.nextCursor?.let { cursor ->
            val method = checkNotNull(returnType.method)
            val expectedType = validator.getCursorType(returnType.containingClass, method)

            check(expectedType == cursor.javaClass) {
                "Expected cursor type ${expectedType.name}, but got ${cursor.javaClass.name} from $method."
            }

            val token = codec.encode(cursor)

            val nextUri = buildNextUri(request.uri, token)

            response.headers.add(HttpHeaders.LINK, "<$nextUri>; rel=\"next\"")
        }

        return body.content
    }

    private fun buildNextUri(uri: URI, token: String): String {
        val queryParameters = uri.rawQuery
            ?.split('&')
            .orEmpty()
            .filterNot { URLDecoder.decode(it.substringBefore('='), Charsets.UTF_8) == "cursor" }

        val nextQuery = (queryParameters + "cursor=$token").joinToString("&")

        val baseUri = uri.toASCIIString()
            .substringBefore('#')
            .substringBefore('?')

        return "$baseUri?$nextQuery"
    }

}