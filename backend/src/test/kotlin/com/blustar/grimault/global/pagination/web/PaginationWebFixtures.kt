package com.blustar.grimault.global.pagination.web

import com.blustar.grimault.global.config.PaginationConfig
import com.blustar.grimault.global.pagination.Cursor
import com.blustar.grimault.global.pagination.CursorSlice
import com.blustar.grimault.global.pagination.TestCursor
import jakarta.servlet.http.HttpServletResponse
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpHeaders
import org.springframework.mock.web.MockServletContext
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext
import org.springframework.web.servlet.config.annotation.EnableWebMvc
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule

@Configuration(proxyBeanMethods = false)
@EnableWebMvc
internal class PaginationTestMvc {
    @Bean
    fun objectMapper(): JsonMapper = JsonMapper.builder()
        .addModule(KotlinModule.Builder().build())
        .build()
}

internal fun paginationContext(vararg controllers: Class<*>) =
    AnnotationConfigWebApplicationContext().apply {
        servletContext = MockServletContext()
        register(PaginationTestMvc::class.java, PaginationConfig::class.java, CursorResponseBodyAdvice::class.java)
        register(*controllers)
    }

internal data class PageContent(val size: Int, val position: String?)
internal data class NamedCursor(val name: String) : Cursor
internal open class ParentCursor(val id: Long) : Cursor
internal class ChildCursor(id: Long) : ParentCursor(id)

@RestController
internal class PageController {
    @CursorPaginated(defaultSize = 3, maxSize = 5)
    @RequestMapping("/pages")
    fun page(request: CursorRequest<TestCursor>, response: HttpServletResponse): CursorSlice<PageContent> {
        response.addHeader(HttpHeaders.LINK, "<https://example.test/help>; rel=\"help\"")
        return CursorSlice(
            listOf(PageContent(request.size, request.cursor?.label)),
            TestCursor((request.cursor?.id ?: 0) + 1, "next"),
        )
    }

    @CursorPaginated(defaultSize = 3, maxSize = 5)
    @RequestMapping("/last")
    fun last(request: CursorRequest<TestCursor>, response: HttpServletResponse): CursorSlice<PageContent> {
        response.addHeader(HttpHeaders.LINK, "<https://example.test/help>; rel=\"help\"")
        return CursorSlice(listOf(PageContent(request.size, request.cursor?.label)), null)
    }

    @RequestMapping("/plain")
    fun plain(): PageContent = PageContent(7, "plain")

    @CursorPaginated(defaultSize = 3, maxSize = 5)
    @RequestMapping("/wrong-type")
    fun wrongType(request: CursorRequest<TestCursor>): CursorSlice<PageContent> =
        CursorSlice(listOf(PageContent(request.size, null)), NamedCursor("wrong"))

    @CursorPaginated(defaultSize = 3, maxSize = 5)
    @RequestMapping("/subtype")
    fun subtype(request: CursorRequest<ParentCursor>): CursorSlice<PageContent> =
        CursorSlice(listOf(PageContent(request.size, null)), ChildCursor(1))
}

internal abstract class InheritedPageController<C : Cursor> {
    @CursorPaginated(defaultSize = 3, maxSize = 5)
    @RequestMapping
    fun page(request: CursorRequest<C>): CursorSlice<PageContent> =
        CursorSlice(listOf(PageContent(request.size, position(request.cursor))), request.cursor?.let(::advance))

    protected abstract fun position(cursor: C?): String?
    protected abstract fun advance(cursor: C): C
}

@RestController
@RequestMapping("/numbered")
internal class NumberedPageController : InheritedPageController<TestCursor>() {
    override fun position(cursor: TestCursor?): String? = cursor?.let { "${it.id}:${it.label}" }
    override fun advance(cursor: TestCursor): TestCursor = cursor.copy(id = cursor.id + 1)
}

@RestController
@RequestMapping("/named")
internal class NamedPageController : InheritedPageController<NamedCursor>() {
    override fun position(cursor: NamedCursor?): String? = cursor?.name
    override fun advance(cursor: NamedCursor): NamedCursor = cursor.copy(name = "${cursor.name}-next")
}

