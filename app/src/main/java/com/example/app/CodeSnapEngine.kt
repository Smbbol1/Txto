package com.example.app

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.text.Layout
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.regex.Pattern
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class ExportFormat(val label: String, val ext: String, val mime: String) {
    WEBP_LOSSLESS("WebP Sin Pérdida", "webp", "image/webp"),
    PNG("PNG", "png", "image/png"),
    JPG("JPG (95%)", "jpg", "image/jpeg")
}

enum class CaptureTheme(
    val label: String,
    val bgColor: Int,
    val headerBg: Int,
    val textColor: Int,
    val metaColor: Int,
    val keywordColor: Int,
    val stringColor: Int,
    val commentColor: Int,
    val lineNumColor: Int
) {
    DARK(
        "Modo Oscuro",
        Color.parseColor("#1E1E1E"),
        Color.parseColor("#141414"),
        Color.parseColor("#E0E0E0"),
        Color.parseColor("#00E676"),
        Color.parseColor("#569CD6"),
        Color.parseColor("#CE9178"),
        Color.parseColor("#6A9955"),
        Color.parseColor("#6E7681")
    ),
    LIGHT(
        "Modo Claro",
        Color.parseColor("#FFFFFF"),
        Color.parseColor("#F1F5F9"),
        Color.parseColor("#1A1A1A"),
        Color.parseColor("#0D6EFD"),
        Color.parseColor("#0033B3"),
        Color.parseColor("#067D17"),
        Color.parseColor("#8C8C8C"),
        Color.parseColor("#94A3B8")
    )
}

enum class FontOption(val label: String, val sizePx: Float) {
    SMALL("Pequeño (22f)", 22f),
    NORMAL("Normal (26f)", 26f),
    LARGE("Grande (30f)", 30f)
}

data class CodeChunk(
    val partNumber: Int,
    val totalParts: Int,
    val startLine: Int,
    val endLine: Int,
    val charCount: Int,
    val numberedBody: String,
    val hasNextPart: Boolean
)

data class ExportSummary(
    val imageUris: List<Uri>,
    val zipUri: Uri?,
    val folderDisplay: String,
    val totalFilesSaved: Int
)

object CodeSnapEngine {

    fun splitContentIntoChunks(rawText: String, maxCharsPerPart: Int): List<CodeChunk> {
        val safeLimit = maxCharsPerPart.coerceAtLeast(300)
        val normalized = rawText.replace("\r\n", "\n").replace("\r", "\n")
        val rawLines = normalized.split("\n")
        val expandedLines = mutableListOf<Pair<Int, String>>()

        rawLines.forEachIndexed { idx, line ->
            val lineNum = idx + 1
            if (line.length <= safeLimit) {
                expandedLines.add(lineNum to line)
            } else {
                var offset = 0
                while (offset < line.length) {
                    val end = (offset + safeLimit).coerceAtMost(line.length)
                    expandedLines.add(lineNum to line.substring(offset, end))
                    offset = end
                }
            }
        }

        val totalDigits = maxOf(4, rawLines.size.toString().length)
        val tempChunks = mutableListOf<Triple<Int, Int, StringBuilder>>()
        var currentBuilder = StringBuilder()
        var currentStartLine = expandedLines.firstOrNull()?.first ?: 1
        var currentEndLine = currentStartLine

        for ((lineNum, text) in expandedLines) {
            val formattedLine = String.format(Locale.US, "%0${totalDigits}d | %s", lineNum, text)
            val addedLen = if (currentBuilder.isEmpty()) formattedLine.length else formattedLine.length + 1
            if (currentBuilder.isNotEmpty() && currentBuilder.length + addedLen > safeLimit) {
                tempChunks.add(Triple(currentStartLine, currentEndLine, currentBuilder))
                currentBuilder = StringBuilder(formattedLine)
                currentStartLine = lineNum
                currentEndLine = lineNum
            } else {
                if (currentBuilder.isNotEmpty()) currentBuilder.append("\n")
                currentBuilder.append(formattedLine)
                currentEndLine = lineNum
            }
        }
        if (currentBuilder.isNotEmpty()) {
            tempChunks.add(Triple(currentStartLine, currentEndLine, currentBuilder))
        }

        val total = tempChunks.size.coerceAtLeast(1)
        return tempChunks.mapIndexed { index, (sLine, eLine, sb) ->
            val body = sb.toString()
            CodeChunk(
                partNumber = index + 1,
                totalParts = total,
                startLine = sLine,
                endLine = eLine,
                charCount = body.length,
                numberedBody = body,
                hasNextPart = (index + 1) < total
            )
        }
    }

    private val keywordPattern: Pattern = Pattern.compile(
        "\\b(fun|class|object|interface|val|var|if|else|when|for|while|return|override|import|package|private|public|internal|protected|suspend|data|enum|sealed|true|false|null)\\b"
    )
    private val stringPattern: Pattern = Pattern.compile("\"([^\"\\\\]|\\\\.)*\"")
    private val lineCommentPattern: Pattern = Pattern.compile("//.*")
    private val blockCommentPattern: Pattern = Pattern.compile("/\\*[\\s\\S]*?\\*/")
    private val linePrefixPattern: Pattern = Pattern.compile("^\\d+\\s\\|", Pattern.MULTILINE)

    fun buildHighlightedCode(text: String, theme: CaptureTheme): SpannableStringBuilder {
        val spannable = SpannableStringBuilder(text)
        applyPattern(spannable, linePrefixPattern, theme.lineNumColor)
        applyPattern(spannable, keywordPattern, theme.keywordColor)
        applyPattern(spannable, stringPattern, theme.stringColor)
        applyPattern(spannable, lineCommentPattern, theme.commentColor)
        applyPattern(spannable, blockCommentPattern, theme.commentColor)
        return spannable
    }

    private fun applyPattern(sb: SpannableStringBuilder, pattern: Pattern, color: Int) {
        val matcher = pattern.matcher(sb)
        while (matcher.find()) {
            sb.setSpan(
                ForegroundColorSpan(color),
                matcher.start(),
                matcher.end(),
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
    }

    fun renderChunkBitmap(
        fileName: String,
        chunk: CodeChunk,
        theme: CaptureTheme,
        fontOption: FontOption
    ): Bitmap {
        val widthPx = 1080
        val paddingPx = 36
        val contentWidth = widthPx - (paddingPx * 2)

        val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.metaColor
            textSize = (fontOption.sizePx * 0.78f).coerceAtLeast(18f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val codePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = theme.textColor
            textSize = fontOption.sizePx
            typeface = Typeface.MONOSPACE
        }

        val headerText = "Archivo: $fileName | Parte ${chunk.partNumber} de ${chunk.totalParts} | " +
            "Líneas: ${chunk.startLine} - ${chunk.endLine} | Caracteres: ${chunk.charCount}"
        val footerText = if (chunk.hasNextPart) {
            "--- Continúa en Parte ${chunk.partNumber + 1} (Línea ${chunk.endLine + 1}) ---"
        } else {
            "--- Fin del archivo ($fileName) ---"
        }

        val headerLayout = createStaticLayout(headerText, metaPaint, contentWidth)
        val styledBody = buildHighlightedCode(chunk.numberedBody, theme)
        val bodyLayout = createStaticLayout(styledBody, codePaint, contentWidth)
        val footerLayout = createStaticLayout(footerText, metaPaint, contentWidth)

        val headerBoxHeight = headerLayout.height + 36
        val totalHeight = (headerBoxHeight + 28 + bodyLayout.height + 32 + footerLayout.height + paddingPx)
            .coerceAtLeast(240)

        val bitmap = Bitmap.createBitmap(widthPx, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(theme.bgColor)

        val headerBgPaint = Paint().apply { color = theme.headerBg }
        canvas.drawRect(0f, 0f, widthPx.toFloat(), headerBoxHeight.toFloat(), headerBgPaint)

        canvas.save()
        canvas.translate(paddingPx.toFloat(), 18f)
        headerLayout.draw(canvas)
        canvas.restore()

        val bodyTop = headerBoxHeight + 28f
        canvas.save()
        canvas.translate(paddingPx.toFloat(), bodyTop)
        bodyLayout.draw(canvas)
        canvas.restore()

        val footerTop = bodyTop + bodyLayout.height + 24f
        canvas.save()
        canvas.translate(paddingPx.toFloat(), footerTop)
        footerLayout.draw(canvas)
        canvas.restore()

        return bitmap
    }

    @Suppress("DEPRECATION")
    private fun createStaticLayout(text: CharSequence, paint: TextPaint, width: Int): StaticLayout {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(6f, 1.0f)
                .setIncludePad(true)
                .build()
        } else {
            StaticLayout(text, paint, width, Layout.Alignment.ALIGN_NORMAL, 1.0f, 6f, true)
        }
    }

    suspend fun exportAllChunks(
        context: Context,
        fileName: String,
        chunks: List<CodeChunk>,
        formats: Set<ExportFormat>,
        theme: CaptureTheme,
        fontOption: FontOption,
        customTreeUri: Uri? = null,
        customFolderLabel: String? = null,
        onProgress: (current: Int, total: Int) -> Unit
    ): ExportSummary = withContext(Dispatchers.IO) {
        val cleanBaseName = fileName.substringBeforeLast(".")
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .ifBlank { "Codigo" }
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val folderName = "${cleanBaseName}_$timestamp"
        val relativeFolder = "${Environment.DIRECTORY_PICTURES}/CapturasCodigo/$folderName"

        val exportDir = File(context.cacheDir, "exports").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        val zipFile = File(exportDir, "$folderName.zip")
        val savedUris = mutableListOf<Uri>()
        val partDigits = maxOf(2, chunks.size.toString().length)
        val activeFormats = formats.ifEmpty { setOf(ExportFormat.WEBP_LOSSLESS) }
        val customTargetSubDirUri = if (customTreeUri != null) {
            createSubdirectoryInTree(context, customTreeUri, folderName)
        } else null

        ZipOutputStream(FileOutputStream(zipFile)).use { zipOut ->
            chunks.forEachIndexed { index, chunk ->
                ensureActive()
                onProgress(index + 1, chunks.size)
                val bitmap = renderChunkBitmap(fileName, chunk, theme, fontOption)
                try {
                    val partTag = String.format(Locale.US, "%0${partDigits}d", chunk.partNumber)
                    val totalTag = String.format(Locale.US, "%0${partDigits}d", chunk.totalParts)
                    for (fmt in activeFormats) {
                        val imgName = "Parte_${partTag}_de_${totalTag}.${fmt.ext}"
                        val tempImg = File(exportDir, imgName)
                        FileOutputStream(tempImg).use { fos ->
                            compressBitmap(bitmap, fmt, fos)
                        }
                        val uri = if (customTargetSubDirUri != null) {
                            insertIntoDocumentTree(context, customTargetSubDirUri, imgName, fmt, tempImg)
                        } else {
                            insertIntoMediaStore(context, relativeFolder, imgName, fmt, tempImg)
                        }
                        if (uri != null) savedUris.add(uri)

                        zipOut.putNextEntry(ZipEntry(imgName))
                        tempImg.inputStream().use { it.copyTo(zipOut) }
                        zipOut.closeEntry()
                        tempImg.delete()
                    }
                } finally {
                    if (!bitmap.isRecycled) {
                        bitmap.recycle()
                    }
                }
            }
        }

        val zipUri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", zipFile)
        }.getOrNull()

        val displayLocation = if (customTargetSubDirUri != null) {
            "${customFolderLabel ?: "Carpeta elegida"}/$folderName"
        } else {
            relativeFolder
        }

        ExportSummary(
            imageUris = savedUris,
            zipUri = zipUri,
            folderDisplay = displayLocation,
            totalFilesSaved = savedUris.size
        )
    }

    @Suppress("DEPRECATION")
    private fun compressBitmap(bitmap: Bitmap, format: ExportFormat, out: FileOutputStream) {
        when (format) {
            ExportFormat.WEBP_LOSSLESS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, out)
                } else {
                    bitmap.compress(Bitmap.CompressFormat.WEBP, 100, out)
                }
            }
            ExportFormat.PNG -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            ExportFormat.JPG -> bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
        }
    }

    private fun createSubdirectoryInTree(context: Context, treeUri: Uri, subDirName: String): Uri? {
        return runCatching {
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                subDirName
            ) ?: parentDocUri
        }.getOrNull()
    }

    private fun insertIntoDocumentTree(
        context: Context,
        targetDirUri: Uri,
        displayName: String,
        format: ExportFormat,
        sourceFile: File
    ): Uri? {
        return runCatching {
            val docUri = DocumentsContract.createDocument(
                context.contentResolver,
                targetDirUri,
                format.mime,
                displayName
            ) ?: return null
            context.contentResolver.openOutputStream(docUri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            }
            docUri
        }.getOrNull()
    }

    private fun insertIntoMediaStore(
        context: Context,
        relativePath: String,
        displayName: String,
        format: ExportFormat,
        sourceFile: File
    ): Uri? {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, format.mime)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, relativePath)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null
        resolver.openOutputStream(uri)?.use { out ->
            sourceFile.inputStream().use { input -> input.copyTo(out) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        }
        return uri
    }
}
