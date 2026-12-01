package com.blustar.grimault.domain.ledger.dto

internal const val VALID_TEXT_PATTERN = "(?s)(?!.*\\x00).*[^\\p{javaWhitespace}\\p{javaSpaceChar}].*"
