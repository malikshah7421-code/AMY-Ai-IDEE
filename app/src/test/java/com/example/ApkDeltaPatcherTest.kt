package com.example.data

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ApkDeltaPatcherTest {
  @get:Rule val tempFolder = TemporaryFolder()

  @Test
  fun `applies AMYPATCH01 copy and insert opcodes to reconstruct target bytes`() = runTest {
    val baseBytes = ByteArray(4096) { (it % 251).toByte() }
    val insertedBytes = "NEW-DEX-PATCH-SECTION".repeat(20).toByteArray()
    val tailBytes = baseBytes.copyOfRange(2048, 4096)
    val expectedTarget = baseBytes.copyOfRange(0, 1024) + insertedBytes + tailBytes

    val baseFile = tempFolder.newFile("base.apk").apply { writeBytes(baseBytes) }
    val patchFile = tempFolder.newFile("update.amypatch")
    val outFile = File(tempFolder.root, "rebuilt.apk")

    val baseSha = sha256(baseBytes)
    val targetSha = sha256(expectedTarget)

    writePatchFile(
      patchFile = patchFile,
      baseSha = baseSha,
      targetSha = targetSha,
      targetSize = expectedTarget.size.toLong(),
    ) { dos ->
      dos.writeByte(1) // OP_COPY
      dos.writeLong(0L)
      dos.writeInt(1024)

      dos.writeByte(2) // OP_INSERT
      dos.writeInt(insertedBytes.size)
      dos.write(insertedBytes)

      dos.writeByte(1) // OP_COPY
      dos.writeLong(2048L)
      dos.writeInt(2048)

      dos.writeByte(0) // OP_END
    }

    var lastProgress = -1
    val result =
      ApkDeltaPatcher.applyPatch(
        baseFile = baseFile,
        patchFile = patchFile,
        outputFile = outFile,
        expectedBaseSha256 = baseSha.toHex(),
        expectedTargetSha256 = targetSha.toHex(),
        onProgress = { pct -> lastProgress = pct },
      )

    assertTrue(result.exists())
    assertArrayEquals(expectedTarget, result.readBytes())
    assertEquals(100, lastProgress)
  }

  @Test
  fun `rejects patch when installed base checksum differs`() = runTest {
    val baseBytes = ByteArray(2048) { 7 }
    val wrongBaseSha = ByteArray(32) { 9 }
    val targetBytes = ByteArray(2048) { 7 }

    val baseFile = tempFolder.newFile("base.apk").apply { writeBytes(baseBytes) }
    val patchFile = tempFolder.newFile("bad_base.amypatch")
    val outFile = File(tempFolder.root, "rebuilt.apk")

    writePatchFile(
      patchFile = patchFile,
      baseSha = wrongBaseSha,
      targetSha = sha256(targetBytes),
      targetSize = targetBytes.size.toLong(),
    ) { dos ->
      dos.writeByte(1)
      dos.writeLong(0L)
      dos.writeInt(2048)
      dos.writeByte(0)
    }

    var failed = false
    try {
      ApkDeltaPatcher.applyPatch(
        baseFile = baseFile,
        patchFile = patchFile,
        outputFile = outFile,
      )
    } catch (_: IllegalArgumentException) {
      failed = true
    }
    assertTrue(failed)
    assertFalse(outFile.exists())
  }

  @Test
  fun `detects signature conflict error messages`() {
    assertTrue(
      ApkUpdateManager.isSignatureConflictMessage(
        "INSTALL_FAILED_UPDATE_INCOMPATIBLE: Existing package com.aistudio.keyforge.amk7x2 signatures do not match newer version; ignoring!",
      ),
    )
    assertFalse(ApkUpdateManager.isSignatureConflictMessage("Insufficient storage space"))
  }

  private fun writePatchFile(
    patchFile: File,
    baseSha: ByteArray,
    targetSha: ByteArray,
    targetSize: Long,
    block: (DataOutputStream) -> Unit,
  ) {
    val bodyOut = ByteArrayOutputStream()
    GZIPOutputStream(bodyOut).use { gz ->
      DataOutputStream(gz).use { dos ->
        dos.write(baseSha)
        dos.write(targetSha)
        dos.writeLong(targetSize)
        block(dos)
      }
    }
    patchFile.outputStream().use { fos ->
      fos.write("AMYPATCH01".toByteArray(Charsets.US_ASCII))
      fos.write(bodyOut.toByteArray())
    }
  }

  private fun sha256(bytes: ByteArray): ByteArray =
    MessageDigest.getInstance("SHA-256").digest(bytes)

  private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
