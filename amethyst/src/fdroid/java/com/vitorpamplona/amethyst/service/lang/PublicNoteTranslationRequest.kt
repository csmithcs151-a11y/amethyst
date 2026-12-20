/*
 * Copyright (c) 2026 Vitor Pamplona
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of
 * this software and associated documentation files (the "Software"), to deal in
 * the Software without restriction, including without limitation the rights to
 * use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies
 * of the Software, and to permit persons to whom the Software is furnished to do
 * so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.
 */
package com.vitorpamplona.amethyst.service.lang

/**
 * The first prototype deliberately accepts only public-note text. There is no API here for
 * private messages, decrypted content, profile metadata, or arbitrary app data.
 */
internal data class PublicNoteTranslationRequest(
    val requestId: String,
    val text: String,
    val sourceLanguage: String,
    val targetLanguage: String,
)

internal enum class TranslationRequestRejection {
    EMPTY_REQUEST_ID,
    REQUEST_ID_TOO_LONG,
    EMPTY_TEXT,
    TEXT_TOO_LONG,
    UNSUPPORTED_LANGUAGE_PAIR,
}

internal object PublicNoteTranslationRequestPolicy {
    const val MAX_REQUEST_ID_LENGTH = 64
    const val MAX_TEXT_LENGTH = 5_000

    fun rejectionReason(request: PublicNoteTranslationRequest): TranslationRequestRejection? {
        if (request.requestId.isBlank()) return TranslationRequestRejection.EMPTY_REQUEST_ID
        if (request.requestId.length > MAX_REQUEST_ID_LENGTH) {
            return TranslationRequestRejection.REQUEST_ID_TOO_LONG
        }
        if (request.text.isBlank()) return TranslationRequestRejection.EMPTY_TEXT
        if (request.text.length > MAX_TEXT_LENGTH) return TranslationRequestRejection.TEXT_TOO_LONG

        // The prototype is pinned to the verified English-to-Spanish model only.
        if (request.sourceLanguage != "en" || request.targetLanguage != "es") {
            return TranslationRequestRejection.UNSUPPORTED_LANGUAGE_PAIR
        }
        return null
    }

    fun accepts(request: PublicNoteTranslationRequest): Boolean =
        rejectionReason(request) == null
}
