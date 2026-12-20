const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const test = require("node:test");
const vm = require("node:vm");

const bridgeSource = fs.readFileSync(
    path.join(__dirname, "../../amethyst/src/fdroid/assets/offline-translation/bridge.js"),
    "utf8",
);

function createBridge() {
    let worker;
    class FakeWorker {
        constructor(url) {
            this.url = url;
            this.messages = [];
            worker = this;
        }

        postMessage(message) {
            this.messages.push(message);
        }
    }

    const window = {};
    vm.runInNewContext(bridgeSource, { Worker: FakeWorker, window });
    return { window, get worker() { return worker; } };
}

test("starts in loading state and accepts a request only after worker readiness", () => {
    const bridge = createBridge();

    assert.deepEqual(JSON.parse(bridge.window.getEngineState()), { state: "loading" });
    assert.equal(bridge.window.submitTranslation("one", "Hello", "en", "es"), false);

    bridge.worker.onmessage({ data: { type: "ready" } });

    assert.deepEqual(JSON.parse(bridge.window.getEngineState()), { state: "ready" });
    assert.equal(bridge.window.submitTranslation("one", "Hello", "en", "es"), true);
    assert.deepEqual(JSON.parse(JSON.stringify(bridge.worker.messages[0])), {
        type: "translate",
        requestId: "one",
        text: "Hello",
        from: "en",
        to: "es",
    });
});

test("allows only one in-flight request and returns its result once", () => {
    const bridge = createBridge();
    bridge.worker.onmessage({ data: { type: "ready" } });

    assert.equal(bridge.window.submitTranslation("one", "Hello", "en", "es"), true);
    assert.equal(bridge.window.submitTranslation("two", "Goodbye", "en", "es"), false);

    bridge.worker.onmessage({
        data: { type: "translated", requestId: "one", from: "en", to: "es", text: "Hola" },
    });

    assert.deepEqual(JSON.parse(bridge.window.takeTranslationResult("one")), {
        type: "translated",
        requestId: "one",
        from: "en",
        to: "es",
        text: "Hola",
    });
    assert.equal(bridge.window.takeTranslationResult("one"), null);
});

test("rejects unsupported language pairs, blank text, and oversized input", () => {
    const bridge = createBridge();
    bridge.worker.onmessage({ data: { type: "ready" } });

    assert.equal(bridge.window.submitTranslation("one", "Hello", "fr", "es"), false);
    assert.equal(bridge.window.submitTranslation("two", "Hello", "en", "fr"), false);
    assert.equal(bridge.window.submitTranslation("three", "  ", "en", "es"), false);
    assert.equal(bridge.window.submitTranslation("four", "x".repeat(5001), "en", "es"), false);
    assert.equal(bridge.worker.messages.length, 0);
});

test("fatal worker initialization disables further requests", () => {
    const bridge = createBridge();
    bridge.worker.onmessage({ data: { type: "fatal", code: "INITIALIZATION_FAILED" } });

    assert.deepEqual(JSON.parse(bridge.window.getEngineState()), { state: "failed" });
    assert.equal(bridge.window.submitTranslation("one", "Hello", "en", "es"), false);
});
