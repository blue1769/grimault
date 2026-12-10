package com.blustar.grimault.global.pagination

import tools.jackson.core.JacksonException
import tools.jackson.databind.ObjectMapper
import java.util.*

class CursorCodec(
    private val objectMapper: ObjectMapper,
) {

    fun encode(cursor: Cursor): String {
        return Base64.getUrlEncoder()
            .withoutPadding()
            .encodeToString(objectMapper.writeValueAsBytes(cursor))
    }

    fun <C : Cursor> decode(token: String, cursorType: Class<C>): C {
        try {
            val bytes = Base64.getUrlDecoder().decode(token)

            return objectMapper.readValue(bytes, cursorType)
                ?: throw IllegalArgumentException("Cursor must not be null.")
        } catch (exception: JacksonException) {
            throw IllegalArgumentException("Invalid cursor token.", exception)
        } catch (exception: IllegalArgumentException) {
            throw IllegalArgumentException("Invalid cursor token.", exception)
        }
    }

}