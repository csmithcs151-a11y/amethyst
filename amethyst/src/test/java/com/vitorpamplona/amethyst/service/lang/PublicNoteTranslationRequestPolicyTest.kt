/*
 * Copyright (c) 2026 Vitor Pamplona
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of
 * this software and associated documentation files (the "Software"), to deal in
 * the Software without restriction, including without limitation the rights to
 * use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies,
 * and to permit persons to whom the Software is furnished to do so, subject to
 * the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.
 */
package com.vitorpamplona.amethyst.service.lang

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PublicNoteTranslationRequestPolicyTest {
    private fun request(
        requestId: String = "req-1",
        text: String = "Good morning",
        sourceLanguage: String = "en",
        targetLanguage: String = "es",
    ) = PublicNoteTranslationRequest(requestId, text, sourceLanguage, targetLanguage)

    @Test
    fun acceptsOnlyThePinnedEnglishSpanishPair() {
        assertTrue(PublicNoteTranslationRequestPolicy.accepts(request()))
        assertFalse(PublicNoteTranslationRequestPolicy.accepts(request(sourceLanguage = "fr")))
        assertFalse(PublicNoteTranslationRequestPolicy.accepts(request(targetLanguage = "fr")))
    }

    @Test
    fun rejectsBlankRequestIdsAndText() {
        assertEquals(
            TranslationRequestRejection.EMPTY_REQUEST_ID,
            PublicNoteTranslationRequestPolicy.rejectionReason(request(requestId = "  ")),
        )
        assertEquals(
            TranslationRequestRejection.EMPTY_TEXT,
            PublicNoteTranslationRequestPolicy.rejectionReason(request(text = " \n ")),
        )
    }

    @Test
    fun rejectsOversizedRequestIdsAndText() {
        assertEquals(
            TranslationRequestRejection.REQUEST_ID_TOO_LONG,
            PublicNoteTranslationRequestPolicy.rejectionReason(
                request(requestId = "x".repeat(PublicNoteTranslationRequestPolicy.MAX_REQUEST_ID_LENGTH + 1)),
            ),
        )
        assertEquals(
            TranslationRequestRejection.TEXT_TOO_LONG,
            PublicNoteTranslationRequestPolicy.rejectionReason(
                request(text = "x".repeat(PublicNoteTranslationRequestPolicy.MAX_TEXT_LENGTH + 1)),
            ),
        )
    }

    @Test
    fun acceptsTextAtTheConfiguredLimit() {
        assertNull(
            PublicNoteTranslationRequestPolicy.rejectionReason(
                request(text = "x".repeat(PublicNoteTranslationRequestPolicy.MAX_TEXT_LENGTH)),
            ),
        )
    }
}
