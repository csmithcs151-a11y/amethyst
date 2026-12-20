/*
 * Copyright (c) 2026 Vitor Pamplona
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of
 * this software and associated documentation files (the "Software"), to deal in
 * the Software without restriction, including without limitation the rights to
 * use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies
 * of the Software, and to permit persons to whom the Software is furnished to
 * do so, subject to the following conditions:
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
 * Immutable first-prototype asset pins. These hashes were calculated from the exact downloads
 * verified by the repository's asset-check workflow. Update them only alongside a reviewed
 * upstream version/model change and its verification evidence.
 */
internal object BergamotAssetCatalog {
    const val RUNTIME_VERSION = "0.4.5"

    private const val BERGAMOT_RELEASE =
        "https://github.com/browsermt/bergamot-translator/releases/download/v0.4.5"

    private const val MOZILLA_MODEL_BASE =
        "https://storage.googleapis.com/moz-fx-translations-data--303e-prod-translations-data/models/en-es/retrain_hr_fix_names_CUAEXUHoQum_cFqh-ZAryw/exported"

    val runtimeWorker = VerifiedBergamotAsset(
        fileName = "bergamot-translator-worker.js",
        url = "$BERGAMOT_RELEASE/bergamot-translator-worker.js",
        sha256 = "c119d3af0995aae1747c904f8db8e49447144330e4c7bf0ace410a6a0e22edf0",
    )

    val runtimeWasm = VerifiedBergamotAsset(
        fileName = "bergamot-translator-worker.wasm",
        url = "$BERGAMOT_RELEASE/bergamot-translator-worker.wasm",
        sha256 = "492c78592c29362ba27c22e5bf1a6a1e70af46341af4089dcffdf99cee1527dc",
    )

    val englishSpanishModel = VerifiedBergamotAsset(
        fileName = "model.enes.intgemm.alphas.bin.gz",
        url = "$MOZILLA_MODEL_BASE/model.enes.intgemm.alphas.bin.gz",
        sha256 = "fe4025fde24a4d5f80533cfb7acd53d0eb7f194dfc2d8f427f0d4563cfb6ac06",
    )

    val englishSpanishLexicalShortlist = VerifiedBergamotAsset(
        fileName = "lex.50.50.enes.s2t.bin.gz",
        url = "$MOZILLA_MODEL_BASE/lex.50.50.enes.s2t.bin.gz",
        sha256 = "37a067966f28ff0ba430fddb7412bc5b07afa2cd2fd5a46d9ad74045a1a06380",
    )

    val englishSpanishVocabulary = VerifiedBergamotAsset(
        fileName = "vocab.enes.spm.gz",
        url = "$MOZILLA_MODEL_BASE/vocab.enes.spm.gz",
        sha256 = "ae2760c04bc6eb5362b16e5c2f145c376bb04bac421c33ba3c0766805e6f03b3",
    )
}

internal data class VerifiedBergamotAsset(
    val fileName: String,
    val url: String,
    val sha256: String,
)
