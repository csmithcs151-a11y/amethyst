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

import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/**
 * Installs a downloaded asset only after its SHA-256 has been verified.
 *
 * The temporary file is created beside [destination], so the final move stays on the same
 * filesystem. A failed or interrupted download never replaces an existing verified asset.
 * The caller transfers ownership of [source]; this method always closes it.
 */
internal object VerifiedAssetInstaller {
    private const val BUFFER_SIZE = 64 * 1024

    @Throws(IOException::class)
    fun install(
        source: InputStream,
        destination: File,
        expectedSha256: String,
        maxBytes: Long,
    ): Long =
        source.use { input ->
            require(expectedSha256.matches(Regex("[0-9a-fA-F]{64}"))) {
                "Expected SHA-256 must contain exactly 64 hexadecimal characters"
            }
            require(maxBytes > 0) { "Maximum asset size must be positive" }

            val parent = destination.absoluteFile.parentFile
                ?: throw IOException("Asset destination has no parent directory")
            if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
                throw IOException("Could not create asset directory: $parent")
            }

            val temporary = Files.createTempFile(parent.toPath(), ".${destination.name}.", ".part")
            var installed = false
            try {
                val digest = MessageDigest.getInstance("SHA-256")
                var totalBytes = 0L

                Files.newOutputStream(temporary).use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue

                        if (totalBytes > maxBytes - read) {
                            throw AssetVerificationException("Asset exceeds the $maxBytes byte limit")
                        }

                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                        totalBytes += read
                    }
                }

                val actualSha256 = digest.digest().toHex()
                if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
                    throw AssetVerificationException("Asset SHA-256 mismatch")
                }

                try {
                    Files.move(
                        temporary,
                        destination.toPath(),
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING,
                    )
                } catch (_: AtomicMoveNotSupportedException) {
                    Files.move(temporary, destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }

                installed = true
                totalBytes
            } finally {
                if (!installed) Files.deleteIfExists(temporary)
            }
        }

    /**
     * Verifies a compressed download, expands it, then verifies the uncompressed bytes before
     * installing the final model file. Neither failed verification can replace an older file.
     */
    @Throws(IOException::class)
    fun installGzip(
        source: InputStream,
        destination: File,
        expectedCompressedSha256: String,
        expectedUncompressedSha256: String,
        maxCompressedBytes: Long,
        maxUncompressedBytes: Long,
    ): Long {
        val parent = destination.absoluteFile.parentFile
            ?: throw IOException("Asset destination has no parent directory")
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Could not create asset directory: $parent")
        }

        val compressedTemporary = Files.createTempFile(
            parent.toPath(),
            ".${destination.name}.",
            ".gz.part",
        ).toFile()

        try {
            install(
                source = source,
                destination = compressedTemporary,
                expectedSha256 = expectedCompressedSha256,
                maxBytes = maxCompressedBytes,
            )

            return FileInputStream(compressedTemporary).use { compressed ->
                install(
                    source = GZIPInputStream(compressed),
                    destination = destination,
                    expectedSha256 = expectedUncompressedSha256,
                    maxBytes = maxUncompressedBytes,
                )
            }
        } finally {
            Files.deleteIfExists(compressedTemporary.toPath())
        }
    }

    private fun ByteArray.toHex(): String = joinToString(separator = "") { byte ->
        "%02x".format(byte.toInt() and 0xff)
    }
}

internal class AssetVerificationException(message: String) : IOException(message)
