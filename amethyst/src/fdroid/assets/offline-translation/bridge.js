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

"use strict";

(() => {
    const MAX_REQUEST_ID_LENGTH = 64;
    const MAX_TEXT_LENGTH = 5000;
    const pending = new Set();
    const completed = new Map();
    let engineState = "loading";

    const worker = new Worker("./bergamot-worker.js");

    worker.onmessage = (event) => {
        const message = event.data;
        if (!message || typeof message !== "object") return;

        if (message.type === "ready") {
            engineState = "ready";
            return;
        }

        if (message.type === "fatal") {
            engineState = "failed";
            return;
        }

        if (typeof message.requestId !== "string" || !pending.has(message.requestId)) {
            return;
        }

        pending.delete(message.requestId);
        completed.set(message.requestId, message);
    };

    worker.onerror = () => {
        engineState = "failed";
    };

    window.getEngineState = () => JSON.stringify({ state: engineState });

    window.submitTranslation = (requestId, text, from, to) => {
        if (engineState !== "ready" ||
            pending.size !== 0 ||
            typeof requestId !== "string" ||
            requestId.length === 0 ||
            requestId.length > MAX_REQUEST_ID_LENGTH ||
            typeof text !== "string" ||
            text.trim().length === 0 ||
            text.length > MAX_TEXT_LENGTH ||
            from !== "en" ||
            to !== "es" ||
            completed.has(requestId)) {
            return false;
        }

        pending.add(requestId);
        worker.postMessage({ type: "translate", requestId, text, from, to });
        return true;
    };

    // Native code polls this one-shot result channel through evaluateJavascript().
    // No JavascriptInterface or general-purpose native bridge is exposed.
    window.takeTranslationResult = (requestId) => {
        if (!completed.has(requestId)) return null;
        const result = completed.get(requestId);
        completed.delete(requestId);
        return JSON.stringify(result);
    };
})();
