package com.blustar.grimault.global.pagination.web

import com.blustar.grimault.global.pagination.CursorCodec
import com.blustar.grimault.global.pagination.TestCursor
import java.net.Socket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Path
import java.time.Duration
import org.apache.catalina.startup.Tomcat
import org.json.JSONArray
import org.json.JSONObject
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.HttpHeaders
import org.springframework.web.servlet.DispatcherServlet
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PaginationHttpTest {
    private val context = paginationContext(
        PageController::class.java,
        NumberedPageController::class.java,
        NamedPageController::class.java,
        BridgePageController::class.java,
    )
    private val tomcat = Tomcat()
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()
    private val codec by lazy { context.getBean(CursorCodec::class.java) }
    private val baseUri by lazy { URI("http://127.0.0.1:${tomcat.connector.localPort}") }

    @BeforeAll
    fun startServer(@TempDir directory: Path) {
        tomcat.setBaseDir(directory.toString())
        tomcat.setPort(0)
        tomcat.connector.setProperty("address", "127.0.0.1")
        val servletContext = tomcat.addContext("", directory.toString())
        Tomcat.addServlet(servletContext, "mvc", DispatcherServlet(context)).loadOnStartup = 1
        servletContext.addServletMapping("/", "mvc")
        tomcat.start()
        assertTrue(context.isActive, "DispatcherServlet must initialize its MVC context on startup")
    }

    @AfterAll
    fun stopServer() {
        try {
            tomcat.stop()
        } finally {
            tomcat.destroy()
            context.close()
        }
    }

    @Test
    fun `Form Body에만 있는 size와 cursor는 페이지네이션 요청에 반영되지 않는다`() {
        val token = codec.encode(TestCursor(12, "from-form"))
        val request = formRequest("/pages", "size=4&cursor=$token")

        val response = send(request)

        val content = pageContent(response)
        assertEquals(3, content.getInt("size"))
        assertTrue(content.has("position") && content.isNull("position"))
        assertEquals("cursor=${codec.encode(TestCursor(1, "next"))}", nextUri(links(response)).rawQuery)
    }

    @Test
    fun `Query와 Form Body에 같은 이름이 있으면 Query의 size와 cursor만 반영된다`() {
        val queryToken = codec.encode(TestCursor(8, "from-query"))
        val bodyToken = codec.encode(TestCursor(12, "from-form"))
        val request = formRequest("/pages?size=2&cursor=$queryToken", "size=4&cursor=$bodyToken")

        val response = send(request)

        val content = pageContent(response)
        assertEquals(2, content.getInt("size"))
        assertEquals("from-query", content.getString("position"))
        assertEquals("size=2&cursor=${codec.encode(TestCursor(9, "next"))}", nextUri(links(response)).rawQuery)
    }

    @Test
    fun `잘못된 Percent Encoding을 원시 HTTP 요청으로 전송하면 HTTP 400과 다음 Link 미발급으로 응답한다`() {
        val request = "GET /pages?size=%32&filter=%ZZ HTTP/1.1\r\nHost: ${baseUri.authority}\r\nConnection: close\r\n\r\n"

        val headers = Socket(baseUri.host, baseUri.port).use { socket ->
            socket.soTimeout = 5000
            socket.getOutputStream().write(request.toByteArray(Charsets.US_ASCII))
            val reader = socket.getInputStream().bufferedReader(Charsets.US_ASCII)
            generateSequence { reader.readLine() }.takeWhile { it.isNotEmpty() }.toList()
        }

        assertEquals("400", headers.first().split(' ')[1])
        assertFalse(headers.drop(1).any { it.startsWith("Link:", ignoreCase = true) })
    }

    @Test
    fun `정상 인코딩된 원시 Query를 Link에 보존하고 그 URI로 후속 페이지를 요청한다`() {
        val uri = baseUri.resolve("/pages?size=%32&filter=%25ZZ")
        val expectedToken = codec.encode(TestCursor(1, "next"))

        val first = get(uri)
        val next = nextUri(links(first))
        val followUp = get(next)

        assertEquals(2, pageContent(first).getInt("size"))
        assertEquals("${baseUri}/pages?size=%32&filter=%25ZZ&cursor=$expectedToken", next.toString())
        val content = pageContent(followUp)
        assertEquals(2, content.getInt("size"))
        assertEquals("next", content.getString("position"))
        assertEquals("size=%32&filter=%25ZZ&cursor=${codec.encode(TestCursor(2, "next"))}", nextUri(links(followUp)).rawQuery)
    }

    @Test
    fun `같은 상속 메서드를 쓰는 각 Controller는 자신의 Cursor를 복원하고 Link에 인코딩한다`() {
        val numberedToken = codec.encode(TestCursor(9, "incoming"))
        val namedToken = codec.encode(NamedCursor("alpha"))

        val numbered = get(baseUri.resolve("/numbered?cursor=$numberedToken"))
        val named = get(baseUri.resolve("/named?cursor=$namedToken"))

        assertEquals("9:incoming", pageContent(numbered).getString("position"))
        assertEquals("alpha", pageContent(named).getString("position"))
        assertEquals(
            baseUri.resolve("/numbered?cursor=${codec.encode(TestCursor(10, "incoming"))}"),
            nextUri(links(numbered)),
        )
        assertEquals(
            baseUri.resolve("/named?cursor=${codec.encode(NamedCursor("alpha-next"))}"),
            nextUri(links(named)),
        )
    }

    @Test
    fun `MVC에 등록된 브리지 엔드포인트는 Cursor를 복원하고 발급한 Link로 후속 요청을 처리한다`() {
        val handler = context.getBean(RequestMappingHandlerMapping::class.java)
            .handlerMethods.values.single { it.beanType == BridgePageController::class.java }
        val uri = baseUri.resolve("/bridge?cursor=${codec.encode(BridgePageController.BridgeCursor(9))}")

        val first = get(uri)
        val next = nextUri(links(first))
        val followUp = get(next)

        assertTrue(handler.method.isBridge, handler.method.toString())
        assertEquals("9", pageContent(first).getString("position"))
        assertEquals(baseUri.resolve("/bridge?cursor=${codec.encode(BridgePageController.BridgeCursor(10))}"), next)
        assertEquals("10", pageContent(followUp).getString("position"))
        assertEquals(
            baseUri.resolve("/bridge?cursor=${codec.encode(BridgePageController.BridgeCursor(11))}"),
            nextUri(links(followUp)),
        )
    }

    @ParameterizedTest
    @ValueSource(strings = ["/wrong-type", "/subtype"])
    fun `기대 Cursor와 다른 타입이나 하위 타입을 응답하면 HTTP 500을 반환한다`(path: String) {
        val uri = baseUri.resolve(path)

        val response = get(uri)

        assertEquals(500, response.statusCode())
        assertTrue(links(response).isEmpty())
    }

    private fun get(uri: URI) = send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5)).GET().build())

    private fun formRequest(path: String, body: String) = HttpRequest.newBuilder(baseUri.resolve(path))
        .timeout(Duration.ofSeconds(5))
        .header(HttpHeaders.CONTENT_TYPE, "application/x-www-form-urlencoded")
        .POST(HttpRequest.BodyPublishers.ofString(body))
        .build()

    private fun send(request: HttpRequest): HttpResponse<String> =
        client.send(request, HttpResponse.BodyHandlers.ofString())

    private fun links(response: HttpResponse<String>): List<String> = response.headers().allValues(HttpHeaders.LINK)

    private fun pageContent(response: HttpResponse<String>): JSONObject {
        assertEquals(200, response.statusCode(), response.body())
        return JSONArray(response.body()).getJSONObject(0)
    }
}

