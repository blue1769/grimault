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
import org.springframework.web.util.UriComponentsBuilder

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
            val expectedType = validator.getCursorType(method)

            check(expectedType.isInstance(cursor)) {
                "Expected cursor type ${expectedType.name}, but got ${cursor.javaClass.name} from $method."
            }

            val token = codec.encode(cursor)

            val nextUri = UriComponentsBuilder.fromUri(request.uri)
                .replaceQueryParam("cursor", token)
                .build(true)
                .toUriString()

            response.headers.add(HttpHeaders.LINK, "<$nextUri>; rel=\"next\"")
        }

        return body.content
    }

}