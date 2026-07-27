package com.inkpage.reader.util

import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/** 文件内容 SHA-256，用于导入去重。 */
object FileHashes {

    fun sha256(file: File): String? =
        runCatching { file.inputStream().use { sha256(it) } }.getOrNull()

    fun sha256(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
