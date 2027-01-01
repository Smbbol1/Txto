package com.example.app
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

private val AmoledColors = darkColorScheme(
    primary = Color(0xFF00E676),
    onPrimary = Color(0xFF000000),
    background = Color(0xFF000000),
    surface = Color(0xFF111111),
    onBackground = Color(0xFFFFFFFF),
    onSurface = Color(0xFFE0E0E0),
    outline = Color(0xFF262626)
)

private data class FileManagerApp(
    val label: String,
    val packageName: String
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = AmoledColors) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF000000)) {
                    CodeSnapScreen()
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CodeSnapScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("codesnap_prefs", Context.MODE_PRIVATE) }

    var fileName by remember { mutableStateOf("") }
    var rawText by remember { mutableStateOf("") }
    var hasCustomFile by remember { mutableStateOf(false) }

    var savedOutputTreeUri by remember {
        mutableStateOf(prefs.getString("output_tree_uri", null)?.let { Uri.parse(it) })
    }
    var savedOutputFolderName by remember {
        mutableStateOf(prefs.getString("output_folder_name", null))
    }

    var rememberedManagerPkg by remember {
        mutableStateOf(prefs.getString("remembered_fm_pkg", null))
    }
    var rememberedManagerLabel by remember {
        mutableStateOf(prefs.getString("remembered_fm_label", null))
    }
    var showFileManagerDialog by remember { mutableStateOf(false) }
    var rememberChoiceChecked by remember { mutableStateOf(true) }
    val installedManagers = remember { queryInstalledFileManagers(context) }

    val presets = listOf(2000, 3000, 3500, 4000, 5000, 6000, 7000)
    var charLimit by remember { mutableIntStateOf(3500) }
    var charInput by remember { mutableStateOf("3500") }

    var selectedFormats by remember { mutableStateOf(setOf(ExportFormat.WEBP_LOSSLESS)) }
    var captureTheme by remember { mutableStateOf(CaptureTheme.DARK) }
    var fontOption by remember { mutableStateOf(FontOption.NORMAL) }

    var exportJob by remember { mutableStateOf<Job?>(null) }
    var isProcessing by remember { mutableStateOf(false) }
    var progressCurrent by remember { mutableIntStateOf(0) }
    var progressTotal by remember { mutableIntStateOf(0) }
    var exportSummary by remember { mutableStateOf<ExportSummary?>(null) }
    var liveError by remember { mutableStateOf<String?>(null) }

    val chunks = remember(rawText, charLimit) {
        if (rawText.isBlank()) {
            emptyList()
        } else {
            runCatching { CodeSnapEngine.splitContentIntoChunks(rawText, charLimit) }
                .onFailure { liveError = "Error al dividir texto: ${it.stackTraceToString()}" }
                .getOrDefault(emptyList())
        }
    }

    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(chunks, captureTheme, fontOption, fileName) {
        val firstChunk = chunks.firstOrNull()
        if (firstChunk == null) {
            val old = previewBitmap
            previewBitmap = null
            if (old != null && !old.isRecycled) old.recycle()
            return@LaunchedEffect
        }
        val rendered = withContext(Dispatchers.Default) {
            runCatching {
                CodeSnapEngine.renderChunkBitmap(fileName, firstChunk, captureTheme, fontOption)
            }.onFailure {
                liveError = "Error en vista previa: ${it.stackTraceToString()}"
            }.getOrNull()
        }
        val old = previewBitmap
        previewBitmap = rendered
        if (old != null && old != rendered && !old.isRecycled) {
            old.recycle()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            previewBitmap?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    val pickDocumentResultLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (uri != null) {
            exportJob = scope.launch {
                runCatching {
                    val name = queryFileName(context, uri)
                    val content = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: error("No se pudo leer el contenido del documento")
                    }
                    if (content.isBlank()) error("El documento .txt seleccionado está vacío")
                    fileName = name
                    rawText = content
                    hasCustomFile = true
                    exportSummary = null
                    liveError = null
                }.onFailure {
                    liveError = "Fallo al cargar documento: ${it.message}\n${it.stackTraceToString()}"
                }
            }
        }
    }

    val pickOutputFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(treeUri, flags)
            }
            val folderTitle = resolveTreeFolderLabel(treeUri)
            savedOutputTreeUri = treeUri
            savedOutputFolderName = folderTitle
            prefs.edit()
                .putString("output_tree_uri", treeUri.toString())
                .putString("output_folder_name", folderTitle)
                .apply()
            Toast.makeText(context, "Carpeta guardada: $folderTitle", Toast.LENGTH_SHORT).show()
        }
    }

    fun launchWithFileManager(targetPackage: String?) {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/plain", "text/*", "application/octet-stream"))
            addCategory(Intent.CATEGORY_OPENABLE)
            if (!targetPackage.isNullOrBlank()) {
                setPackage(targetPackage)
            }
        }
        runCatching {
            pickDocumentResultLauncher.launch(intent)
        }.onFailure {
            val fallback = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                type = "*/*"
                addCategory(Intent.CATEGORY_OPENABLE)
            }
            pickDocumentResultLauncher.launch(fallback)
        }
    }

    fun onRequestSelectDocument() {
        if (!rememberedManagerPkg.isNullOrBlank()) {
            launchWithFileManager(if (rememberedManagerPkg == "SYSTEM_DEFAULT") null else rememberedManagerPkg)
        } else {
            rememberChoiceChecked = true
            showFileManagerDialog = true
        }
    }

    if (showFileManagerDialog) {
        AlertDialog(
            onDismissRequest = { showFileManagerDialog = false },
            containerColor = Color(0xFF141414),
            title = {
                Text("Elegir gestor de archivos", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (rememberChoiceChecked) Color(0xFF0D2818) else Color(0xFF1E1E1E)).border(1.dp, if (rememberChoiceChecked) Color(0xFF00E676) else Color(0xFF2E2E2E), RoundedCornerShape(10.dp)).clickable { rememberChoiceChecked = !rememberChoiceChecked }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(if (rememberChoiceChecked) Icons.Default.Bookmark else Icons.Default.BookmarkBorder, contentDescription = null, tint = if (rememberChoiceChecked) Color(0xFF00E676) else Color(0xFF9E9E9E), modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(text = if (rememberChoiceChecked) "Recordar gestor elegido" else "Preguntar siempre al abrir", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Checkbox(checked = rememberChoiceChecked, onCheckedChange = { rememberChoiceChecked = it }, colors = CheckboxDefaults.colors(checkedColor = Color(0xFF00E676), checkmarkColor = Color.Black))
                    }
                    Text(
                        text = "Selecciona con qué aplicación quieres abrir tu documento .txt:",
                        color = Color(0xFFB0B0B0),
                        fontSize = 12.sp
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        installedManagers.forEach { app ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF1E1E1E))
                                    .border(1.dp, Color(0xFF2E2E2E), RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (rememberChoiceChecked) {
                                            rememberedManagerPkg = app.packageName
                                            rememberedManagerLabel = app.label
                                            prefs.edit()
                                                .putString("remembered_fm_pkg", app.packageName)
                                                .putString("remembered_fm_label", app.label)
                                                .apply()
                                        }
                                        showFileManagerDialog = false
                                        launchWithFileManager(app.packageName)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, tint = Color(0xFF00E676), modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(app.label, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text(app.packageName, color = Color(0xFF888888), fontSize = 10.sp)
                                }
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF1E1E1E))
                                .border(1.dp, Color(0xFF2E2E2E), RoundedCornerShape(10.dp))
                                .clickable {
                                    if (rememberChoiceChecked) { rememberedManagerPkg = "SYSTEM_DEFAULT"; rememberedManagerLabel = "Selector del sistema"; prefs.edit().putString("remembered_fm_pkg", "SYSTEM_DEFAULT").putString("remembered_fm_label", "Selector del sistema").apply() }; showFileManagerDialog = false
                                    launchWithFileManager(null)
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Folder, contentDescription = null, tint = Color(0xFF00E676), modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("Selector del sistema Android", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        }
                    }

                    }
            },
            confirmButton = {
                TextButton(onClick = { showFileManagerDialog = false }) {
                    Text("Cancelar", color = Color(0xFF00E676))
                }
            }
        )
    }

    val cfg = LocalConfiguration.current
    val isTablet = cfg.screenWidthDp >= 600
    val isCompact = cfg.screenWidthDp < 380
    Scaffold(containerColor = Color(0xFF000000)) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(
            modifier = Modifier
                .widthIn(max = if (isTablet) 720.dp else 540.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (isTablet) 24.dp else if (isCompact) 12.dp else 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(if (isTablet) 16.dp else 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Texto a Imágenes Pro",
                        fontSize = if (isTablet) 26.sp else if (isCompact) 19.sp else 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Convierte documentos .txt en imágenes individuales",
                        fontSize = if (isTablet) 13.sp else 11.sp,
                        color = Color(0xFF9E9E9E),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .wrapContentWidth()
                            .background(Color(0xFF0D2818), RoundedCornerShape(20.dp))
                            .border(1.dp, Color(0xFF00E676), RoundedCornerShape(20.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("1080px HD", color = Color(0xFF00E676), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                    Row(
                        modifier = Modifier
                            .wrapContentWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xFF141414))
                            .border(1.dp, if (!rememberedManagerPkg.isNullOrBlank()) Color(0xFF00E676) else Color(0xFF2E2E2E), RoundedCornerShape(20.dp))
                            .clickable {
                                rememberChoiceChecked = !rememberedManagerPkg.isNullOrBlank()
                                showFileManagerDialog = true
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (!rememberedManagerPkg.isNullOrBlank()) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                            contentDescription = null,
                            tint = Color(0xFF00E676),
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = rememberedManagerLabel ?: "Elegir gestor",
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            if (liveError != null) {
                LiveErrorBanner(
                    errorText = liveError!!,
                    onCopy = {
                        copyTextToClipboard(context, liveError!!)
                        Toast.makeText(context, "Error copiado al portapapeles", Toast.LENGTH_SHORT).show()
                    },
                    onDismiss = { liveError = null }
                )
            }

            SectionCard(title = "1. Documento .txt") {
                Button(
                    onClick = { onRequestSelectDocument() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF00E676),
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (hasCustomFile) "Cambiar ($fileName)" else "Añadir documento .txt",
                        fontWeight = FontWeight.Bold,
                        fontSize = if (isCompact) 13.sp else 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(10.dp))
                if (isProcessing) {
                    SectionCard(title = "Convirtiendo documento a imágenes") {
                        Text(
                            text = "Generando imagen $progressCurrent de $progressTotal...",
                            color = Color(0xFF00E676),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Spacer(Modifier.height(8.dp))
                        val ratio = if (progressTotal > 0) progressCurrent.toFloat() / progressTotal else 0f
                        LinearProgressIndicator(
                            progress = { ratio },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                            color = Color(0xFF00E676),
                            trackColor = Color(0xFF262626)
                        )
                    }
                }

                Button(
                    onClick = {
                        if (!hasCustomFile || chunks.isEmpty()) {
                            Toast.makeText(context, "Primero añade un documento .txt", Toast.LENGTH_SHORT).show()
                            onRequestSelectDocument()
                            return@Button
                        }
                        isProcessing = true
                        exportSummary = null
                        liveError = null
                        scope.launch {
                            runCatching {
                                CodeSnapEngine.exportAllChunks(
                                    context = context,
                                    fileName = fileName,
                                    chunks = chunks,
                                    formats = selectedFormats,
                                    theme = captureTheme,
                                    fontOption = fontOption,
                                    customTreeUri = savedOutputTreeUri,
                                    customFolderLabel = savedOutputFolderName
                                ) { cur, tot ->
                                    progressCurrent = cur
                                    progressTotal = tot
                                }
                            }.onSuccess { summary ->
                                exportSummary = summary
                                Toast.makeText(
                                    context,
                                    "Convertidas ${summary.totalFilesSaved} imagen(es) en ${summary.folderDisplay}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }.onFailure { err ->
                                liveError = "Error al convertir documento: ${err.message}\n${err.stackTraceToString()}"
                            }
                            isProcessing = false
                        }
                    },
                    enabled = !isProcessing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF00E676),
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Image, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (hasCustomFile && chunks.isNotEmpty()) {
                            "Convertir documento .txt (${chunks.size} imágenes)"
                        } else {
                            "Convertir documento .txt"
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
                    Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    enabled = isProcessing,
                            onClick = { exportJob?.cancel(); exportJob = null; isProcessing = false; Toast.makeText(context, "Conversion cancelada", Toast.LENGTH_SHORT).show() },
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                            border = BorderStroke(1.dp, Color(0xFFFF5252)),
                            shape = RoundedCornerShape(12.dp)
                        ) { Text("Cancelar conversion", color = Color(0xFFFF5252), fontWeight = FontWeight.Bold, fontSize = 14.sp) }

                val summary = exportSummary
                if (summary != null) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF0D2818)),
                        border = BorderStroke(1.dp, Color(0xFF00E676)),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF00E676))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "${summary.totalFilesSaved} imagen(es) guardadas en ${summary.folderDisplay}",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Button(
                                onClick = { shareMultipleImages(context, summary.imageUris) },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF00E676),
                                    contentColor = Color.Black
                                ),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Share, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Compartir todas las imágenes (${summary.imageUris.size})", fontWeight = FontWeight.Bold)
                            }
                            if (summary.zipUri != null) {
                                OutlinedButton(
                                    onClick = { shareZipFile(context, summary.zipUri) },
                                    modifier = Modifier.fillMaxWidth(),
                                    border = BorderStroke(1.dp, Color(0xFF00E676)),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.FolderZip, contentDescription = null, tint = Color(0xFF00E676))
                                    Spacer(Modifier.width(8.dp))
                                    Text("Exportar / Compartir como .ZIP", color = Color(0xFF00E676), fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (!rememberedManagerLabel.isNullOrBlank()) {
                            "Gestor recordado: $rememberedManagerLabel"
                        } else {
                            "Gestor: Preguntar al abrir"
                        },
                        fontSize = 11.sp,
                        color = Color(0xFF9E9E9E)
                    )
                    TextButton(
                        onClick = {
                            rememberChoiceChecked = !rememberedManagerPkg.isNullOrBlank()
                            showFileManagerDialog = true
                        }
                    ) {
                        Text(
                            text = if (!rememberedManagerPkg.isNullOrBlank()) "Cambiar gestor" else "Elegir gestor",
                            color = Color(0xFF00E676),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                if (hasCustomFile && rawText.isNotBlank()) {
                    val lineCount = remember(rawText) { rawText.replace("\r\n", "\n").split("\n").size }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Description, contentDescription = null, tint = Color(0xFF00E676), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "$fileName • ${rawText.length} caracteres • $lineCount líneas • ${chunks.size} imagen(es)",
                            fontSize = 12.sp,
                            color = Color(0xFFE0E0E0)
                        )
                    }
                } else {
                    Text(
                        text = "Ningún documento .txt cargado. Presiona el botón verde para añadir tu archivo.",
                        fontSize = 12.sp,
                        color = Color(0xFF9E9E9E)
                    )
                }
            }

            SectionCard(title = "2. Carpeta de Destino") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = savedOutputFolderName ?: "Pictures/CapturasCodigo (Predeterminada)",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = if (savedOutputTreeUri != null) "Carpeta personalizada recordada" else "Se guardará en la galería por defecto",
                            color = Color(0xFF9E9E9E),
                            fontSize = 11.sp
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { pickOutputFolderLauncher.launch(savedOutputTreeUri) },
                        border = BorderStroke(1.dp, Color(0xFF00E676)),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = null, tint = Color(0xFF00E676), modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Elegir carpeta", color = Color(0xFF00E676), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                if (savedOutputTreeUri != null) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        onClick = {
                            savedOutputTreeUri = null
                            savedOutputFolderName = null
                            prefs.edit().remove("output_tree_uri").remove("output_folder_name").apply()
                            Toast.makeText(context, "Restaurada carpeta por defecto", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Text("Restaurar carpeta predeterminada", color = Color(0xFF9E9E9E), fontSize = 11.sp)
                    }
                }
            }

            SectionCard(title = "3. Caracteres por Fotografía") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { preset ->
                        FilterChip(
                            selected = charLimit == preset,
                            onClick = {
                                charLimit = preset
                                charInput = preset.toString()
                            },
                            label = { Text("%,d".format(preset), fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF00E676),
                                selectedLabelColor = Color.Black
                            )
                        )
                    }
                    FilterChip(
                        selected = charLimit !in presets,
                        onClick = { },
                        label = { Text("Personalizado") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Color(0xFF00E676),
                            selectedLabelColor = Color.Black
                        )
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = charInput,
                    onValueChange = { value ->
                        val digits = value.filter { it.isDigit() }.take(6)
                        charInput = digits
                        val parsed = digits.toIntOrNull()
                        if (parsed != null && parsed >= 300) {
                            charLimit = parsed
                        }
                    },
                    label = { Text("Cantidad exacta de caracteres (mín. 300)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF00E676),
                        unfocusedBorderColor = Color(0xFF262626)
                    )
                )
            }


            val bmp = previewBitmap
            if (hasCustomFile && bmp != null && !bmp.isRecycled) {
                SectionCard(title = "Vista Previa (Imagen 1 de ${chunks.size})") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, Color(0xFF262626), RoundedCornerShape(10.dp))
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Vista previa Imagen 1",
                            modifier = Modifier.fillMaxWidth(),
                            alignment = Alignment.TopCenter,
                            contentScale = ContentScale.FillWidth
                        )
                    }
                }
            }

            SectionCard(title = "4. Formatos de Salida") {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExportFormat.entries.forEach { fmt ->
                        val isSelected = fmt in selectedFormats
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                val updated = if (isSelected && selectedFormats.size > 1) {
                                    selectedFormats - fmt
                                } else {
                                    selectedFormats + fmt
                                }
                                selectedFormats = updated
                            },
                            label = { Text(fmt.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF00E676),
                                selectedLabelColor = Color.Black
                            )
                        )
                    }
                }
            }

            SectionCard(title = "5. Apariencia y Lectura") {
                Text("Tema de captura:", fontSize = 12.sp, color = Color(0xFF9E9E9E))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CaptureTheme.entries.forEach { theme ->
                        FilterChip(
                            selected = captureTheme == theme,
                            onClick = { captureTheme = theme },
                            label = { Text(theme.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF00E676),
                                selectedLabelColor = Color.Black
                            )
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Tamaño de fuente:", fontSize = 12.sp, color = Color(0xFF9E9E9E))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FontOption.entries.forEach { fOpt ->
                        FilterChip(
                            selected = fontOption == fOpt,
                            onClick = { fontOption = fOpt },
                            label = { Text(fOpt.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF00E676),
                                selectedLabelColor = Color.Black
                            )
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
        }
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF111111)),
        border = BorderStroke(1.dp, Color(0xFF262626)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(text = title, color = Color(0xFF00E676), fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun LiveErrorBanner(errorText: String, onCopy: () -> Unit, onDismiss: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Color(0xFF260C0C)),
        border = BorderStroke(1.dp, Color(0xFFFF5252)),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = Color(0xFFFF5252))
                Spacer(Modifier.width(6.dp))
                Text("Auditor de Errores en Vivo", color = Color(0xFFFF5252), fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Text(text = errorText.take(400), color = Color(0xFFFFCDD2), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onCopy,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF5252), contentColor = Color.White),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Copiar error", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(8.dp)) {
                    Text("Cerrar", color = Color.White, fontSize = 12.sp)
                }
            }
        }
    }
}

private fun queryInstalledFileManagers(context: Context): List<FileManagerApp> {
    val pm = context.packageManager
    val probeIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
        type = "*/*"
        addCategory(Intent.CATEGORY_OPENABLE)
    }
    val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.queryIntentActivities(probeIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
    } else {
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(probeIntent, PackageManager.MATCH_DEFAULT_ONLY)
    }
    return resolved
        .mapNotNull { info ->
            val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
            if (pkg == context.packageName) return@mapNotNull null
            val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
            FileManagerApp(label = label, packageName = pkg)
        }
        .distinctBy { it.packageName }
        .sortedBy { it.label.lowercase() }
}

private fun resolveTreeFolderLabel(treeUri: Uri): String {
    val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return "Carpeta personalizada"
    return docId.substringAfter(":", docId).ifBlank { "Almacenamiento principal" }
}

private fun queryFileName(context: Context, uri: Uri): String {
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (cursor.moveToFirst() && nameIndex >= 0) return cursor.getString(nameIndex) ?: "Documento.txt"
    }
    return uri.lastPathSegment?.substringAfterLast("/") ?: "Documento.txt"
}

private fun shareMultipleImages(context: Context, uris: List<Uri>) {
    if (uris.isEmpty()) return
    val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "image/*"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Compartir imágenes generadas"))
}

private fun shareZipFile(context: Context, zipUri: Uri) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/zip"
        putExtra(Intent.EXTRA_STREAM, zipUri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Exportar archivo .ZIP"))
}

private fun copyTextToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Error CodeSnap Pro", text))
}
