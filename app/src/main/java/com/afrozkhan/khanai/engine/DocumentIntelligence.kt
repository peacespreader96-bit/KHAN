package com.afrozkhan.khanai.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.afrozkhan.khanai.data.local.DocumentChunkEntity
import com.afrozkhan.khanai.data.local.DocumentDao
import com.afrozkhan.khanai.data.local.DocumentEntity
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.BufferedReader
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.util.zip.ZipInputStream
import kotlin.math.ln

data class RetrievedChunk(
    val documentTitle: String,
    val pageNumber: Int,
    val text: String,
    val score: Double
)

object LocalRagRetriever {
    private val tokenRegex = Regex("[a-z0-9_]+")

    fun retrieveTopChunks(
        query: String,
        chunks: List<DocumentChunkEntity>,
        topK: Int = 4
    ): List<RetrievedChunk> {
        if (chunks.isEmpty() || query.isBlank()) return emptyList()
        val queryTerms = tokenize(query).filter { it.length >= 2 }.toSet()
        if (queryTerms.isEmpty()) return emptyList()

        val docFreq = mutableMapOf<String, Int>()
        val chunkTokenLists = chunks.map { tokenize(it.text) }
        for (tokens in chunkTokenLists) {
            val uniq = tokens.toSet()
            for (term in queryTerms) {
                if (term in uniq) docFreq[term] = (docFreq[term] ?: 0) + 1
            }
        }

        val totalDocs = chunks.size.toDouble()
        val scored = chunks.mapIndexedNotNull { idx, chunk ->
            val tokens = chunkTokenLists[idx]
            if (tokens.isEmpty()) return@mapIndexedNotNull null
            var score = 0.0
            for (term in queryTerms) {
                val tf = tokens.count { it == term }.toDouble()
                if (tf > 0.0) {
                    val df = (docFreq[term] ?: 1).toDouble()
                    val idf = ln((totalDocs + 1.0) / (df + 0.5)) + 1.0
                    score += (tf / (tf + 1.5)) * idf
                }
            }
            if (score > 0.0) {
                RetrievedChunk(chunk.documentTitle, chunk.pageNumber, chunk.text, score)
            } else null
        }

        return scored.sortedByDescending { it.score }.take(topK)
    }

    private fun tokenize(text: String): List<String> =
        tokenRegex.findAll(text.lowercase()).map { it.value }.toList()
}

class DocumentIntelligence(
    private val context: Context,
    private val documentDao: DocumentDao
) {
    private val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
    private var pdfBoxInitialized = false

    suspend fun importDocument(uri: Uri): Result<DocumentEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val name = queryName(uri) ?: "document_${System.currentTimeMillis()}.txt"
            val mime = context.contentResolver.getType(uri) ?: "text/plain"
            val dest = File(docsDir, "${System.currentTimeMillis()}_${name.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                    }
                }
            } ?: error("Could not read selected document.")

            val ext = name.substringAfterLast('.', "").lowercase()
            val pages: List<Pair<Int, String>> = when (ext) {
                "pdf" -> extractPdfPages(dest)
                "docx" -> listOf(1 to extractDocxText(dest))
                else -> listOf(1 to extractPlainTextBounded(dest))
            }

            val chunks = mutableListOf<DocumentChunkEntity>()
            var chunkCounter = 0
            val placeholderDocId = 0L
            for ((pageNum, pageText) in pages) {
                for (piece in splitIntoChunks(pageText, chunkSize = 750, overlap = 120)) {
                    chunks.add(
                        DocumentChunkEntity(
                            documentId = placeholderDocId,
                            documentTitle = name,
                            pageNumber = pageNum,
                            chunkIndex = chunkCounter++,
                            text = piece
                        )
                    )
                }
            }

            val docEntity = DocumentEntity(
                title = name,
                mimeType = mime,
                filePath = dest.absolutePath,
                pageCount = pages.size.coerceAtLeast(1),
                chunkCount = chunks.size,
                fileSizeBytes = dest.length()
            )
            val docId = documentDao.insertDocument(docEntity)
            if (chunks.isNotEmpty()) {
                documentDao.insertChunks(chunks.map { it.copy(documentId = docId) })
            }
            docEntity.copy(id = docId)
        }
    }

    suspend fun queryLocalRag(query: String, selectedDocIds: List<Long>): List<RetrievedChunk> =
        withContext(Dispatchers.IO) {
            val pool = if (selectedDocIds.isEmpty()) {
                documentDao.getAllChunks()
            } else {
                documentDao.getChunksForDocuments(selectedDocIds)
            }
            LocalRagRetriever.retrieveTopChunks(query, pool, topK = 4)
        }

    suspend fun deleteDocument(doc: DocumentEntity) = withContext(Dispatchers.IO) {
        runCatching { File(doc.filePath).delete() }
        documentDao.deleteDocument(doc)
    }

    private fun extractPdfPages(file: File): List<Pair<Int, String>> {
        if (!pdfBoxInitialized) {
            PDFBoxResourceLoader.init(context.applicationContext)
            pdfBoxInitialized = true
        }
        val results = mutableListOf<Pair<Int, String>>()
        PDDocument.load(file).use { pdf ->
            val stripper = PDFTextStripper()
            val total = pdf.numberOfPages.coerceAtMost(200)
            for (p in 1..total) {
                stripper.startPage = p
                stripper.endPage = p
                val text = stripper.getText(pdf).trim()
                if (text.isNotBlank()) results.add(p to text)
            }
        }
        return results
    }

    private fun extractDocxText(file: File): String {
        val sb = StringBuilder()
        ZipInputStream(file.inputStream()).use { zis ->
            while (true) {
                val entry = zis.nextEntry ?: break
                if (entry.name == "word/document.xml") {
                    val factory = XmlPullParserFactory.newInstance()
                    val parser = factory.newPullParser()
                    parser.setInput(zis, "UTF-8")
                    var event = parser.eventType
                    while (event != XmlPullParser.END_DOCUMENT) {
                        if (event == XmlPullParser.TEXT) {
                            sb.append(parser.text)
                        } else if (event == XmlPullParser.END_TAG && parser.name == "p") {
                            sb.append("\n")
                        }
                        event = parser.next()
                    }
                    break
                }
                zis.closeEntry()
            }
        }
        return sb.toString().trim()
    }

    private fun extractPlainTextBounded(file: File, maxChars: Int = 400_000): String {
        val sb = StringBuilder()
        BufferedReader(InputStreamReader(file.inputStream(), Charsets.UTF_8)).use { br ->
            val buf = CharArray(8192)
            while (sb.length < maxChars) {
                val n = br.read(buf)
                if (n <= 0) break
                sb.append(buf, 0, n)
            }
        }
        return sb.toString()
    }

    private fun splitIntoChunks(text: String, chunkSize: Int, overlap: Int): List<String> {
        val clean = text.replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) return emptyList()
        if (clean.length <= chunkSize) return listOf(clean)
        val out = mutableListOf<String>()
        var start = 0
        while (start < clean.length) {
            val end = (start + chunkSize).coerceAtMost(clean.length)
            out.add(clean.substring(start, end))
            if (end == clean.length) break
            start = (end - overlap).coerceAtLeast(start + 1)
        }
        return out
    }

    private fun queryName(uri: Uri): String? {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) return c.getString(0)
        }
        return uri.lastPathSegment
    }
}
