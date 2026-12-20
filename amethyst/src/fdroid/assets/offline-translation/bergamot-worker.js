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

/*
 * Version-matched adapter for the Bergamot v0.4.5 Emscripten runtime.
 * This worker deliberately supports only the verified English -> Spanish model.
 * It receives public-note text only; private-message handling is not implemented here.
 */

"use strict";

const MAX_REQUEST_ID_LENGTH = 64;
const MAX_TEXT_LENGTH = 5000;
const MODEL_ROOT = "./models/en-es/";
const RUNTIME_SCRIPT = "./bergamot-translator-worker.js";
const RUNTIME_WASM = "./bergamot-translator-worker.wasm";

let translator = null;
let initializationError = null;

function postError(type, requestId, code) {
    self.postMessage({ type, requestId: requestId || null, code });
}

async function fetchBytes(path) {
    const url = new URL(path, self.location.href);
    if (url.origin !== self.location.origin) {
        throw new Error("Cross-origin asset rejected");
    }

    const response = await fetch(url.href, {
        cache: "no-store",
        credentials: "omit",
        redirect: "error",
    });
    if (!response.ok) {
        throw new Error("Local translation asset unavailable");
    }
    return response.arrayBuffer();
}

function createAlignedMemory(bytes, alignment) {
    const memory = new self.Module.AlignedMemory(bytes.byteLength, alignment);
    memory.getByteArrayView().set(new Int8Array(bytes));
    return memory;
}

async function initializeRuntime() {
    const wasmBinary = await fetchBytes(RUNTIME_WASM);

    await new Promise((resolve, reject) => {
        let settled = false;
        const finish = (callback, value) => {
            if (settled) return;
            settled = true;
            callback(value);
        };

        self.Module = {
            wasmBinary,
            onRuntimeInitialized: () => finish(resolve),
            onAbort: () => finish(reject, new Error("Bergamot runtime aborted")),
        };

        try {
            importScripts(RUNTIME_SCRIPT);
        } catch (error) {
            finish(reject, error);
        }
    });
}

async function initializeModel() {
    const [modelBytes, shortlistBytes, vocabularyBytes] = await Promise.all([
        fetchBytes(MODEL_ROOT + "model.enes.intgemm.alphas.bin"),
        fetchBytes(MODEL_ROOT + "lex.50.50.enes.s2t.bin"),
        fetchBytes(MODEL_ROOT + "vocab.enes.spm"),
    ]);

    const modelMemory = createAlignedMemory(modelBytes, 256);
    const shortlistMemory = createAlignedMemory(shortlistBytes, 64);
    const vocabularyMemory = createAlignedMemory(vocabularyBytes, 64);
    const vocabularies = new self.Module.AlignedMemoryList();
    vocabularies.push_back(vocabularyMemory);

    const config = [
        "beam-size: 1",
        "normalize: 1.0",
        "word-penalty: 0",
        "alignment: soft",
        "max-length-break: 128",
        "mini-batch-words: 1024",
        "workspace: 128",
        "max-length-factor: 2.0",
        "skip-cost: true",
        "cpu-threads: 0",
        "quiet: true",
        "quiet-translation: true",
        "gemm-precision: int8shiftAll",
    ].join("\n");

    const model = new self.Module.TranslationModel(
        config,
        modelMemory,
        shortlistMemory,
        vocabularies,
        null
    );
    const service = new self.Module.BlockingService({ cacheSize: 0 });

    translator = {
        model,
        service,
        modelMemory,
        shortlistMemory,
        vocabularyMemory,
        vocabularies,
    };
}

async function initialize() {
    await initializeRuntime();
    await initializeModel();
    self.postMessage({ type: "ready", runtimeVersion: "0.4.5", from: "en", to: "es" });
}

function translate(text) {
    const input = new self.Module.VectorString();
    const options = new self.Module.VectorResponseOptions();
    let output = null;

    try {
        input.push_back(text);
        options.push_back({ qualityScores: false, alignment: false, html: false });
        output = translator.service.translate(translator.model, input, options);
        return output.get(0).getTranslatedText();
    } finally {
        if (output) output.delete();
        options.delete();
        input.delete();
    }
}

self.onmessage = (event) => {
    const message = event.data;
    if (!message || typeof message !== "object") {
        postError("error", null, "INVALID_REQUEST");
        return;
    }

    if (message.type === "dispose") {
        if (translator) {
            try {
                translator.service.delete();
                translator.model.delete();
                translator.vocabularies.delete();
                translator.vocabularyMemory.delete();
                translator.shortlistMemory.delete();
                translator.modelMemory.delete();
            } catch (_) {
                // Worker termination remains the definitive cleanup boundary.
            }
        }
        self.close();
        return;
    }

    const requestId = typeof message.requestId === "string" ? message.requestId : "";
    if (message.type !== "translate" ||
        requestId.length === 0 ||
        requestId.length > MAX_REQUEST_ID_LENGTH ||
        typeof message.text !== "string" ||
        message.text.trim().length === 0 ||
        message.text.length > MAX_TEXT_LENGTH ||
        message.from !== "en" ||
        message.to !== "es") {
        postError("error", requestId, "INVALID_REQUEST");
        return;
    }

    if (initializationError || !translator) {
        postError("error", requestId, "ENGINE_NOT_READY");
        return;
    }

    try {
        const result = translate(message.text);
        if (typeof result !== "string" || result.length === 0) {
            postError("error", requestId, "EMPTY_TRANSLATION");
            return;
        }
        self.postMessage({ type: "translated", requestId, from: "en", to: "es", text: result });
    } catch (_) {
        postError("error", requestId, "TRANSLATION_FAILED");
    }
};

initialize().catch(() => {
    initializationError = true;
    postError("fatal", null, "INITIALIZATION_FAILED");
});
