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

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import org.json.JSONObject
import org.json.JSONTokener

/**
 * Hosts the F-Droid-only Bergamot worker on a locked-down, same-origin WebView.
 *
 * No JavascriptInterface is exposed. Native code sends bounded requests with evaluateJavascript
 * and polls a one-shot result channel. Every URL is intercepted and served from app assets or
 * the app-private verified-asset directory; external navigation and network requests are blocked.
 *
 * Construct, start, translate, and close this object on the main thread.
 */
internal class BergamotWebViewHost(
    context: Context,
    private val assetDirectory: File,
) : AutoCloseable {
    companion object {
        private const val HOST = "appassets.androidplatform.net"
        private const val BASE_URL = "https://$HOST/translation/"
        private const val ENGINE_START_TIMEOUT_MS = 120_000L
        private const val TRANSLATION_TIMEOUT_MS = 60_000L
        private const val POLL_INTERVAL_MS = 100L

        private val requiredFiles = listOf(
            "bergamot-translator-worker.js",
            "bergamot-translator-worker.wasm",
            "model.enes.intgemm.alphas.bin",
            "lex.50.50.enes.s2t.bin",
            "vocab.enes.spm",
        )
    }

    private val appContext = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    val view: WebView = WebView(context)

    private var started = false
    private var closed = false
    private var ready = false
    private var activeRequestId: String? = null
    private var readyCallback: ((Result<Unit>) -> Unit)? = null

    fun start(callback: (Result<Unit>) -> Unit) {
        checkMainThread()
        check(!started) { "Translation WebView host has already been started" }
        started = true

        val missing = requiredFiles.filterNot { File(assetDirectory, it).isFile }
        if (missing.isNotEmpty()) {
            callback(Result.failure(IOException("Verified translation assets are missing")))
            return
        }

        readyCallback = callback
        configureWebView()
        view.loadUrl(BASE_URL + "index.html")
    }

    fun translate(
        request: PublicNoteTranslationRequest,
        callback: (Result<String>) -> Unit,
    ) {
        checkMainThread()
        if (closed || !ready) {
            callback(Result.failure(IOException("Offline translation engine is not ready")))
            return
        }
        if (!PublicNoteTranslationRequestPolicy.accepts(request)) {
            callback(Result.failure(IllegalArgumentException("Translation request is not supported")))
            return
        }
        if (activeRequestId != null) {
            callback(Result.failure(IllegalStateException("A translation is already running")))
            return
        }

        activeRequestId = request.requestId
        val script = "window.submitTranslation(" +
            "${JSONObject.quote(request.requestId)}," +
            "${JSONObject.quote(request.text)}," +
            "${JSONObject.quote(request.sourceLanguage)}," +
            "${JSONObject.quote(request.targetLanguage)})"

        view.evaluateJavascript(script) { accepted ->
            if (closed || activeRequestId != request.requestId) return@evaluateJavascript
            if (accepted != "true") {
                activeRequestId = null
                callback(Result.failure(IOException("Translation worker rejected the request")))
                return@evaluateJavascript
            }
            pollTranslationResult(
                request.requestId,
                SystemClock.uptimeMillis() + TRANSLATION_TIMEOUT_MS,
                callback,
            )
        }
    }

    private fun configureWebView() {
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = false
            databaseEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            loadsImagesAutomatically = false
            mediaPlaybackRequiresUserGesture = true
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            blockNetworkLoads = true
            cacheMode = android.webkit.WebSettings.LOAD_NO_CACHE
        }
        view.setLayerType(View.LAYER_TYPE_NONE, null)
        view.webChromeClient = null
        view.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest,
            ): WebResourceResponse = intercept(request.url)

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest,
            ): Boolean = true

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                pollEngineState(SystemClock.uptimeMillis() + ENGINE_START_TIMEOUT_MS)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: android.webkit.WebResourceError?,
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    finishStart(Result.failure(IOException("Offline translation page failed to load")))
                }
            }
        }
    }

    private fun intercept(uri: Uri): WebResourceResponse {
        if (uri.scheme != "https" || uri.host != HOST || uri.port != -1) {
            return blockedResponse()
        }

        val asset = openAllowedAsset(uri.encodedPath ?: return blockedResponse())
            ?: return blockedResponse()

        val headers = mutableMapOf("X-Content-Type-Options" to "nosniff")
        if (asset.mimeType == "text/html") {
            headers["Content-Security-Policy"] =
                "default-src 'none'; script-src 'self' 'wasm-unsafe-eval'; " +
                "worker-src 'self'; connect-src 'self'; base-uri 'none'; " +
                "form-action 'none'; frame-ancestors 'none'"
        }

        return WebResourceResponse(
            asset.mimeType,
            asset.encoding,
            200,
            "OK",
            headers,
            asset.stream,
        )
    }

    private fun openAllowedAsset(path: String): ServedAsset? =
        when (path) {
            "/translation/index.html" ->
                appContext.assets.open("offline-translation/index.html").asAsset("text/html", "UTF-8")
            "/translation/bridge.js" ->
                appContext.assets.open("offline-translation/bridge.js").asAsset("text/javascript", "UTF-8")
            "/translation/bergamot-worker.js" ->
                appContext.assets.open("offline-translation/bergamot-worker.js").asAsset("text/javascript", "UTF-8")
            "/translation/bergamot-translator-worker.js" ->
                openPrivateFile("bergamot-translator-worker.js", "text/javascript")
            "/translation/bergamot-translator-worker.wasm" ->
                openPrivateFile("bergamot-translator-worker.wasm", "application/wasm")
            "/translation/models/en-es/model.enes.intgemm.alphas.bin" ->
                openPrivateFile("model.enes.intgemm.alphas.bin", "application/octet-stream")
            "/translation/models/en-es/lex.50.50.enes.s2t.bin" ->
                openPrivateFile("lex.50.50.enes.s2t.bin", "application/octet-stream")
            "/translation/models/en-es/vocab.enes.spm" ->
                openPrivateFile("vocab.enes.spm", "application/octet-stream")
            else -> null
        }

    private fun openPrivateFile(name: String, mimeType: String): ServedAsset? {
        val root = assetDirectory.canonicalFile
        val file = File(root, name).canonicalFile
        if (file.parentFile != root || !file.isFile) return null
        return FileInputStream(file).asAsset(mimeType, null)
    }

    private fun pollEngineState(deadline: Long) {
        if (closed || ready || readyCallback == null) return
        view.evaluateJavascript("window.getEngineState && window.getEngineState()") { raw ->
            if (closed || readyCallback == null) return@evaluateJavascript
            val json = decodeJavascriptString(raw)
            val state = try {
                json?.let { JSONObject(it).optString("state") }
            } catch (_: Exception) {
                null
            }

            when (state) {
                "ready" -> {
                    ready = true
                    finishStart(Result.success(Unit))
                }
                "failed" -> finishStart(Result.failure(IOException("Offline translation engine failed to initialize")))
                else -> {
                    if (SystemClock.uptimeMillis() >= deadline) {
                        finishStart(Result.failure(IOException("Offline translation engine startup timed out")))
                    } else {
                        handler.postDelayed({ pollEngineState(deadline) }, POLL_INTERVAL_MS)
                    }
                }
            }
        }
    }

    private fun pollTranslationResult(
        requestId: String,
        deadline: Long,
        callback: (Result<String>) -> Unit,
    ) {
        if (closed || activeRequestId != requestId) return

        view.evaluateJavascript(
            "window.takeTranslationResult(${JSONObject.quote(requestId)})",
        ) { raw ->
            if (closed || activeRequestId != requestId) return@evaluateJavascript

            val resultJson = decodeJavascriptString(raw)
            if (resultJson == null) {
                if (SystemClock.uptimeMillis() >= deadline) {
                    activeRequestId = null
                    close()
                    callback(Result.failure(IOException("Offline translation timed out")))
                } else {
                    handler.postDelayed(
                        { pollTranslationResult(requestId, deadline, callback) },
                        POLL_INTERVAL_MS,
                    )
                }
                return@evaluateJavascript
            }

            activeRequestId = null
            try {
                val result = JSONObject(resultJson)
                if (result.optString("type") == "translated") {
                    callback(Result.success(result.getString("text")))
                } else {
                    callback(Result.failure(IOException(result.optString("code", "Translation failed"))))
                }
            } catch (_: Exception) {
                callback(Result.failure(IOException("Invalid response from offline translation worker")))
            }
        }
    }

    private fun finishStart(result: Result<Unit>) {
        val callback = readyCallback ?: return
        readyCallback = null
        callback(result)
    }

    private fun decodeJavascriptString(raw: String?): String? =
        try {
            raw?.let { JSONTokener(it).nextValue() as? String }
        } catch (_: Exception) {
            null
        }

    private fun checkMainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) {
            "BergamotWebViewHost must be used on the main thread"
        }
    }

    override fun close() {
        checkMainThread()
        if (closed) return
        closed = true
        ready = false
        readyCallback = null
        activeRequestId = null
        handler.removeCallbacksAndMessages(null)
        view.stopLoading()
        view.loadUrl("about:blank")
        view.removeAllViews()
        view.destroy()
    }

    private data class ServedAsset(
        val mimeType: String,
        val encoding: String?,
        val stream: InputStream,
    )

    private fun InputStream.asAsset(mimeType: String, encoding: String?): ServedAsset =
        ServedAsset(mimeType, encoding, this)

    private fun blockedResponse() = WebResourceResponse(
        "text/plain",
        "UTF-8",
        403,
        "Forbidden",
        mapOf("X-Content-Type-Options" to "nosniff"),
        ByteArrayInputStream(ByteArray(0)),
    )
}
