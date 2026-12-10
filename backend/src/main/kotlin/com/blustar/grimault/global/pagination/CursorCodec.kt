package com.blustar.grimault.global.pagination

import tools.jackson.core.JacksonException
import tools.jackson.databind.ObjectMapper
import java.nio.ByteBuffer
import java.util.*

class CursorCodec(
    private val objectMapper: ObjectMapper,
) {

    fun encode(cursor: Cursor): String {
        return encodeBase64UrlWithoutPadding(objectMapper.writeValueAsBytes(cursor))
    }

    fun <C : Cursor> decode(token: String, cursorType: Class<C>): C {
        try {
            val bytes = Base64.getUrlDecoder().decode(token)

            require(encodeBase64UrlWithoutPadding(bytes) == token) {
                "Cursor token must use Base64URL without padding."
            }

            val json = Charsets.UTF_8.newDecoder()
                .decode(ByteBuffer.wrap(bytes))
                .toString()

            return objectMapper.readValue(json, cursorType)
                ?: throw IllegalArgumentException("Cursor must not be null.")
        } catch (exception: JacksonException) {
            throw IllegalArgumentException("Invalid cursor token.", exception)
        } catch (exception: CharacterCodingException) {
            throw IllegalArgumentException("Invalid cursor token.", exception)
        } catch (exception: IllegalArgumentException) {
            throw IllegalArgumentException("Invalid cursor token.", exception)
        }
    }

    private fun encodeBase64UrlWithoutPadding(source: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(source)

}