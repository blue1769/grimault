package com.blustar.grimault.global.config

import org.openapitools.jackson.nullable.JsonNullableJackson3Module
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import tools.jackson.databind.JacksonModule
import tools.jackson.databind.cfg.CoercionAction
import tools.jackson.databind.cfg.CoercionInputShape
import tools.jackson.databind.type.LogicalType

@Configuration
class JacksonConfig {

    @Bean
    fun jsonNullableModule(): JacksonModule {
        return JsonNullableJackson3Module()
    }

    @Bean
    fun strictCoercionCustomizer(): JsonMapperBuilderCustomizer {
        return JsonMapperBuilderCustomizer { builder ->
            builder.withCoercionConfig(LogicalType.Integer) {
                it.setCoercion(CoercionInputShape.String, CoercionAction.Fail)
            }.withCoercionConfig(LogicalType.Float) {
                it.setCoercion(CoercionInputShape.String, CoercionAction.Fail)
            }.withCoercionConfig(LogicalType.Boolean) {
                it.setCoercion(CoercionInputShape.String, CoercionAction.Fail)
                it.setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
            }.withCoercionConfig(LogicalType.Textual) {
                it.setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                it.setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                it.setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail)
            }
        }
    }

}
