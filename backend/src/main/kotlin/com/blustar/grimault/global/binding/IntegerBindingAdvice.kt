package com.blustar.grimault.global.binding

import org.springframework.web.bind.WebDataBinder
import org.springframework.web.bind.annotation.ControllerAdvice
import org.springframework.web.bind.annotation.InitBinder
import java.beans.PropertyEditorSupport

@ControllerAdvice
class IntegerBindingAdvice {

    @InitBinder
    fun initBinder(binder: WebDataBinder) {
        listOf(Int::class.java, Int::class.javaObjectType).forEach {
            binder.registerCustomEditor(
                it,
                object : PropertyEditorSupport() {
                    override fun setAsText(text: String) {
                        value = text.toInt()
                    }
                },
            )
        }

        listOf(Long::class.java, Long::class.javaObjectType).forEach {
            binder.registerCustomEditor(
                it,
                object : PropertyEditorSupport() {
                    override fun setAsText(text: String) {
                        value = text.toLong()
                    }
                },
            )
        }
    }

}