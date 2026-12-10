package com.blustar.grimault.global.pagination.web

import com.blustar.grimault.global.pagination.CursorCodec
import com.blustar.grimault.global.pagination.TestCursor
import java.net.URI
import org.json.JSONArray
import org.json.JSONObject
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.HttpHeaders
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PaginationMvcTest {
    private val context = paginationContext(PageController::class.java)
    private val mvc by lazy { MockMvcBuilders.webAppContextSetup(context).build() }
    private val codec by lazy { context.getBean(CursorCodec::class.java) }

    @BeforeAll
    fun startMvc() = context.refresh()

    @AfterAll
    fun closeMvc() = context.close()

    @Test
    fun `size와 cursor를 생략하면 기본 크기와 null로 요청 모델을 구성한다`() {
        val uri = URI("/pages")

        val response = mvc.perform(get(uri)).andReturn().response

        assertEquals(200, response.status)
        val content = JSONArray(response.contentAsString).getJSONObject(0)
        assertEquals(3, content.getInt("size"))
        assertTrue(content.has("position") && content.isNull("position"))
    }

    @ParameterizedTest
    @CsvSource("2, 2", "5, 5", "999, 5", "2147483647, 5")
    fun `유효한 크기는 상한까지 유지하고 Link에 기존 size 요청값을 보존한다`(size: Int, expected: Int) {
        val uri = URI("/pages?size=$size")

        val response = mvc.perform(get(uri)).andReturn().response

        assertEquals(200, response.status)
        assertEquals(expected, JSONArray(response.contentAsString).getJSONObject(0).getInt("size"))
        assertTrue(nextUri(response.getHeaders(HttpHeaders.LINK)).rawQuery.startsWith("size=$size&cursor="))
    }

    @Test
    fun `인코딩된 size와 cursor 이름을 해석하고 응답에서 기존 cursor를 교체한다`() {
        val token = codec.encode(TestCursor(9, "incoming"))
        val uri = URI("/pages?%73ize=2&%63ursor=$token")

        val response = mvc.perform(get(uri)).andReturn().response

        assertEquals(200, response.status)
        val content = JSONArray(response.contentAsString).getJSONObject(0)
        assertEquals(2, content.getInt("size"))
        assertEquals("incoming", content.getString("position"))
        val nextToken = codec.encode(TestCursor(10, "next"))
        assertEquals("%73ize=2&cursor=$nextToken", nextUri(response.getHeaders(HttpHeaders.LINK)).rawQuery)
    }

    @ParameterizedTest
    @ValueSource(strings = ["size=0", "size=-1", "size=", "size=1.5", "size=text", "cursor=", "cursor=*", "size=2147483648", "size=-2147483649"])
    fun `유효하지 않은 size 또는 cursor는 HTTP 400을 반환한다`(query: String) {
        val uri = URI("/pages?$query")

        val response = mvc.perform(get(uri)).andReturn().response

        assertEquals(400, response.status)
    }

    @ParameterizedTest
    @ValueSource(strings = ["size=2&size=4", "cursor=a&cursor=b", "size=2&%73ize=4", "cursor=a&%63ursor=b"])
    fun `동일한 페이지네이션 파라미터가 중복되면 HTTP 400을 반환한다`(query: String) {
        val uri = URI("/pages?$query")

        val result = mvc.perform(get(uri)).andReturn()

        assertEquals(400, result.response.status)
        val exception = assertInstanceOf(
            MethodArgumentTypeMismatchException::class.java,
            result.resolvedException,
        )
        assertEquals(query.substringBefore('='), exception.name)
        assertTrue(exception.value is List<*>)
    }

    @Test
    fun `콘텐츠를 JSON 배열로 반환하고 전체 다음 페이지 URI를 기존 Link에 추가한다`() {
        val requestUri = URI("http://localhost/api/pages?filter=a=b&filter=c%26d%3De&flag&filter=c%26d%3De")
        val token = codec.encode(TestCursor(1, "next"))

        val response = mvc.perform(get(requestUri).contextPath("/api")).andReturn().response

        assertEquals(200, response.status)
        val content = JSONArray(response.contentAsString)
        assertEquals(1, content.length())
        assertEquals(3, content.getJSONObject(0).getInt("size"))
        assertEquals(
            listOf("<https://example.test/help>; rel=\"help\"", "<$requestUri&cursor=$token>; rel=\"next\""),
            response.getHeaders(HttpHeaders.LINK),
        )
    }

    @Test
    fun `기존 cursor를 다음 토큰으로 교체하고 다른 원시 파라미터를 보존한다`() {
        val cursor = codec.encode(TestCursor(9, "incoming"))
        val uri = URI("/pages?before=1&cursor=$cursor&after=2")
        val nextToken = codec.encode(TestCursor(10, "next"))

        val response = mvc.perform(get(uri)).andReturn().response

        assertEquals(200, response.status)
        assertEquals("incoming", JSONArray(response.contentAsString).getJSONObject(0).getString("position"))
        assertEquals("before=1&after=2&cursor=$nextToken", nextUri(response.getHeaders(HttpHeaders.LINK)).rawQuery)
    }

    @Test
    fun `마지막 페이지에서는 기존 Link만 유지한다`() {
        val uri = URI("/last")

        val response = mvc.perform(get(uri)).andReturn().response

        assertEquals(200, response.status)
        assertEquals(listOf("<https://example.test/help>; rel=\"help\""), response.getHeaders(HttpHeaders.LINK))
    }

    @Test
    fun `페이지네이션 미적용 엔드포인트에서는 일반 응답을 유지한다`() {
        val uri = URI("/plain?size=0&cursor=")

        val response = mvc.perform(get(uri)).andReturn().response

        assertEquals(200, response.status)
        assertEquals("plain", JSONObject(response.contentAsString).getString("position"))
        assertTrue(response.getHeaders(HttpHeaders.LINK).isEmpty())
    }
}

internal fun nextUri(links: List<String>): URI {
    val next = links.single { it.endsWith(">; rel=\"next\"") }
    assertTrue(next.startsWith("<"), next)
    return URI(next.removePrefix("<").removeSuffix(">; rel=\"next\""))
}

