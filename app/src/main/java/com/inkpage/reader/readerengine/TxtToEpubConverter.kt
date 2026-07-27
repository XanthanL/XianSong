package com.inkpage.reader.readerengine

import timber.log.Timber
import java.io.File
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 将纯文本 TXT 转换为最小合法 EPUB 3，供 Readium 渲染（Readium 不直接支持 TXT）。
 *
 * - 编码探测：BOM → UTF-8 严格解码 → GBK 回退
 * - 章节切分：按常见中英文章节标题正则切分；无标题时按篇幅分块
 */
@Singleton
class TxtToEpubConverter @Inject constructor() {

    /** 转换 [txtFile] 为 EPUB，写入 [epubFile]。成功返回 true。 */
    fun convert(txtFile: File, epubFile: File, bookTitle: String): Boolean = runCatching {
        val text = readTextSmart(txtFile)
        val chapters = splitChapters(text)
        writeEpub(epubFile, bookTitle, chapters)
        true
    }.getOrElse {
        Timber.e(it, "TXT 转 EPUB 失败")
        epubFile.delete()
        false
    }

    // ---------- 编码探测 ----------

    private fun readTextSmart(file: File): String {
        val bytes = file.readBytes()
        // BOM 检测
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
        }
        // UTF-8 严格解码，失败回退 GBK（中文 TXT 常见 GBK/GB18030 编码）
        return try {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes))
                .toString()
        } catch (e: CharacterCodingException) {
            String(bytes, Charset.forName("GB18030"))
        }
    }

    // ---------- 章节切分 ----------

    data class Chapter(val title: String, val paragraphs: List<String>)

    private val chapterRegex = Regex(
        """^\s*(?:第\s*[零一二三四五六七八九十百千万0-9０-９]+\s*[章卷节回集部篇]|(?:Chapter|CHAPTER)\s+\d+)\b.{0,40}$"""
    )

    private fun splitChapters(text: String): List<Chapter> {
        val lines = text.lines()
        val headingIndices = lines.withIndex()
            .filter { (_, line) -> line.length <= 50 && chapterRegex.matches(line) }
            .map { it.index }

        if (headingIndices.size < 2) {
            return chunkBySize(lines)
        }

        val chapters = mutableListOf<Chapter>()
        // 首个标题之前的内容作为前言
        if (headingIndices.first() > 0) {
            val preface = lines.subList(0, headingIndices.first()).filterNotBlank()
            if (preface.isNotEmpty()) chapters.add(Chapter("前言", preface))
        }
        headingIndices.forEachIndexed { i, start ->
            val end = headingIndices.getOrNull(i + 1) ?: lines.size
            val title = lines[start].trim()
            val body = lines.subList(start + 1, end).filterNotBlank()
            chapters.add(Chapter(title, body))
        }
        return chapters
    }

    /** 无章节标题时按约 10000 字分块。 */
    private fun chunkBySize(lines: List<String>): List<Chapter> {
        val paragraphs = lines.filterNotBlank()
        if (paragraphs.isEmpty()) return listOf(Chapter("正文", listOf("（空白文档）")))
        val chapters = mutableListOf<Chapter>()
        var current = mutableListOf<String>()
        var currentSize = 0
        for (p in paragraphs) {
            current.add(p)
            currentSize += p.length
            if (currentSize >= 10_000) {
                chapters.add(Chapter("第 ${chapters.size + 1} 部分", current))
                current = mutableListOf()
                currentSize = 0
            }
        }
        if (current.isNotEmpty()) chapters.add(Chapter("第 ${chapters.size + 1} 部分", current))
        // 只有一块时不显示"部分"编号
        return if (chapters.size == 1) listOf(Chapter("正文", chapters[0].paragraphs)) else chapters
    }

    private fun List<String>.filterNotBlank(): List<String> =
        map { it.trim() }.filter { it.isNotEmpty() }

    // ---------- EPUB 打包 ----------

    private fun writeEpub(epubFile: File, title: String, chapters: List<Chapter>) {
        ZipOutputStream(epubFile.outputStream().buffered()).use { zip ->
            // EPUB 规范：mimetype 必须为第一个条目且不压缩
            val mimetype = "application/epub+zip".toByteArray(StandardCharsets.US_ASCII)
            val entry = ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mimetype.size.toLong()
                crc = CRC32().apply { update(mimetype) }.value
            }
            zip.putNextEntry(entry)
            zip.write(mimetype)
            zip.closeEntry()

            zip.writeText("META-INF/container.xml", containerXml())
            zip.writeText("OEBPS/content.opf", contentOpf(title, chapters.size))
            zip.writeText("OEBPS/nav.xhtml", navXhtml(title, chapters))
            chapters.forEachIndexed { i, chapter ->
                zip.writeText("OEBPS/chapter_$i.xhtml", chapterXhtml(chapter))
            }
        }
    }

    private fun ZipOutputStream.writeText(path: String, content: String) {
        putNextEntry(ZipEntry(path))
        write(content.toByteArray(StandardCharsets.UTF_8))
        closeEntry()
    }

    private fun containerXml() = """
        <?xml version="1.0" encoding="UTF-8"?>
        <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
          <rootfiles>
            <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
          </rootfiles>
        </container>
    """.trimIndent()

    private fun contentOpf(title: String, chapterCount: Int): String {
        val manifest = buildString {
            append("""<item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>""")
            for (i in 0 until chapterCount) {
                append("""<item id="ch$i" href="chapter_$i.xhtml" media-type="application/xhtml+xml"/>""")
            }
        }
        val spine = buildString {
            for (i in 0 until chapterCount) append("""<itemref idref="ch$i"/>""")
        }
        return """
            <?xml version="1.0" encoding="UTF-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="uid">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:identifier id="uid">urn:uuid:${java.util.UUID.randomUUID()}</dc:identifier>
                <dc:title>${escapeXml(title)}</dc:title>
                <dc:language>zh</dc:language>
                <meta property="dcterms:modified">2024-01-01T00:00:00Z</meta>
              </metadata>
              <manifest>$manifest</manifest>
              <spine>$spine</spine>
            </package>
        """.trimIndent()
    }

    private fun navXhtml(title: String, chapters: List<Chapter>): String {
        val items = chapters.mapIndexed { i, chapter ->
            """<li><a href="chapter_$i.xhtml">${escapeXml(chapter.title)}</a></li>"""
        }.joinToString("\n          ")
        return """
            <?xml version="1.0" encoding="UTF-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
            <head><title>${escapeXml(title)}</title></head>
            <body>
              <nav epub:type="toc">
                <h1>目录</h1>
                <ol>
                  $items
                </ol>
              </nav>
            </body>
            </html>
        """.trimIndent()
    }

    private fun chapterXhtml(chapter: Chapter): String {
        val body = chapter.paragraphs.joinToString("\n") { "<p>${escapeXml(it)}</p>" }
        return """
            <?xml version="1.0" encoding="UTF-8"?>
            <html xmlns="http://www.w3.org/1999/xhtml">
            <head><title>${escapeXml(chapter.title)}</title></head>
            <body>
              <h2>${escapeXml(chapter.title)}</h2>
              $body
            </body>
            </html>
        """.trimIndent()
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
