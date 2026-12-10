package com.blustar.grimault.global.config

import com.blustar.grimault.global.pagination.CursorCodec
import com.blustar.grimault.global.pagination.web.CursorArgumentResolver
import com.blustar.grimault.global.pagination.web.PaginationContractValidator
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Lazy
import org.springframework.web.method.support.HandlerMethodArgumentResolver
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping
import tools.jackson.databind.ObjectMapper

@Configuration
class PaginationConfig {

    @Bean
    fun cursorCodec(objectMapper: ObjectMapper): CursorCodec =
        CursorCodec(objectMapper)

    @Bean
    fun paginationContractValidator(
        @Lazy @Qualifier("requestMappingHandlerMapping") handlerMapping: RequestMappingHandlerMapping,
        @Lazy @Qualifier("requestMappingHandlerAdapter") handlerAdapter: RequestMappingHandlerAdapter,
    ): PaginationContractValidator =
        PaginationContractValidator(handlerMapping, handlerAdapter)

    @Bean
    fun cursorArgumentResolver(
        codec: CursorCodec,
        validator: PaginationContractValidator,
    ): CursorArgumentResolver =
        CursorArgumentResolver(codec, validator)

    @Bean
    fun paginationWebMvcConfigure(resolver: CursorArgumentResolver): WebMvcConfigurer =
        object : WebMvcConfigurer {
            override fun addArgumentResolvers(resolvers: MutableList<HandlerMethodArgumentResolver>) {
                resolvers.add(resolver)
            }
        }
}