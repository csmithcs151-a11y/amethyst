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
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.
 */
package com.vitorpamplona.amethyst.service.lang

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.GZIPOutputStream
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VerifiedAssetInstallerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun installsOnlyWhenChecksumMatches() {
        val bytes = "verified translation runtime".toByteArray()
        val destination = File(temporaryFolder.root, "runtime/worker.js")

        val installedBytes = VerifiedAssetInstaller.install(
            source = ByteArrayInputStream(bytes),
            destination = destination,
            expectedSha256 = bytes.sha256(),
            maxBytes = 1024,
        )

        assertEquals(bytes.size.toLong(), installedBytes)
        assertTrue(destination.isFile)
        assertTrue(bytes.contentEquals(destination.readBytes()))
        assertNoPartialFiles(destination.parentFile)
    }

    @Test
    fun checksumMismatchDoesNotReplaceExistingAsset() {
        val destination = File(temporaryFolder.root, "runtime/worker.js")
        destination.parentFile.mkdirs()
        destination.writeText("previous verified version")

        assertThrows(AssetVerificationException::class.java) {
            VerifiedAssetInstaller.install(
                source = ByteArrayInputStream("tampered runtime".toByteArray()),
                destination = destination,
                expectedSha256 = "0".repeat(64),
                maxBytes = 1024,
            )
        }

        assertEquals("previous verified version", destination.readText())
        assertNoPartialFiles(destination.parentFile)
    }

    @Test
    fun oversizedAssetIsRejectedAndPartialFileIsRemoved() {
        val destination = File(temporaryFolder.root, "runtime/worker.wasm")

        assertThrows(AssetVerificationException::class.java) {
            VerifiedAssetInstaller.install(
                source = ByteArrayInputStream(ByteArray(33)),
                destination = destination,
                expectedSha256 = ByteArray(33).sha256(),
                maxBytes = 32,
            )
        }

        assertFalse(destination.exists())
        assertNoPartialFiles(destination.parentFile)
    }

    @Test
    fun malformedExpectedChecksumIsRejected() {
        val destination = File(temporaryFolder.root, "runtime/worker.js")

        assertThrows(IllegalArgumentException::class.java) {
            VerifiedAssetInstaller.install(
                source = ByteArrayInputStream(byteArrayOf(1)),
                destination = destination,
                expectedSha256 = "not-a-checksum",
                maxBytes = 1024,
            )
        }

        assertFalse(destination.exists())
    }

    @Test
    fun installsGzipOnlyAfterBothChecksumsMatch() {
        val uncompressed = "offline translation model".toByteArray()
        val compressed = uncompressed.gzip()
        val destination = File(temporaryFolder.root, "models/model.bin")

        val installedBytes = VerifiedAssetInstaller.installGzip(
            source = ByteArrayInputStream(compressed),
            destination = destination,
            expectedCompressedSha256 = compressed.sha256(),
            expectedUncompressedSha256 = uncompressed.sha256(),
            maxCompressedBytes = 1024,
            maxUncompressedBytes = 1024,
        )

        assertEquals(uncompressed.size.toLong(), installedBytes)
        assertTrue(uncompressed.contentEquals(destination.readBytes()))
        assertNoPartialFiles(destination.parentFile)
    }

    @Test
    fun uncompressedChecksumMismatchDoesNotReplaceExistingModel() {
        val uncompressed = "tampered model".toByteArray()
        val compressed = uncompressed.gzip()
        val destination = File(temporaryFolder.root, "models/model.bin")
        destination.parentFile.mkdirs()
        destination.writeText("previous verified model")

        assertThrows(AssetVerificationException::class.java) {
            VerifiedAssetInstaller.installGzip(
                source = ByteArrayInputStream(compressed),
                destination = destination,
                expectedCompressedSha256 = compressed.sha256(),
                expectedUncompressedSha256 = "0".repeat(64),
                maxCompressedBytes = 1024,
                maxUncompressedBytes = 1024,
            )
        }

        assertEquals("previous verified model", destination.readText())
        assertNoPartialFiles(destination.parentFile)
    }

    @Test
    fun compressedChecksumMismatchDoesNotInstallModel() {
        val uncompressed = "offline translation model".toByteArray()
        val compressed = uncompressed.gzip()
        val destination = File(temporaryFolder.root, "models/model.bin")

        assertThrows(AssetVerificationException::class.java) {
            VerifiedAssetInstaller.installGzip(
                source = ByteArrayInputStream(compressed),
                destination = destination,
                expectedCompressedSha256 = "0".repeat(64),
                expectedUncompressedSha256 = uncompressed.sha256(),
                maxCompressedBytes = 1024,
                maxUncompressedBytes = 1024,
            )
        }

        assertFalse(destination.exists())
        assertNoPartialFiles(destination.parentFile)
    }

    private fun assertNoPartialFiles(directory: File) {
        assertTrue(directory.listFiles().orEmpty().none { it.name.endsWith(".part") })
    }

    private fun ByteArray.gzip(): ByteArray {
        val output = ByteArrayOutputStream()
        GZIPOutputStream(output).use { it.write(this) }
        return output.toByteArray()
    }

    private fun ByteArray.sha256(): String =
        MessageDigest.getInstance("SHA-256")
            .digest(this)
            .joinToString(separator = "") { "%02x".format(it.toInt() and 0xff) }
}
