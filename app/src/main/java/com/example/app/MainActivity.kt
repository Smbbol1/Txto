package com.example.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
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
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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

    var fileName by remember { mutableStateOf("Ejemplo.kt") }
    var rawText by remember {
        mutableStateOf(
            "package com.example.demo\n\n// Muestra de vista previa en vivo\nfun saludar(usuario: String): String {\n    val mensaje = \"Hola \$usuario, listo para capturar\"\n    if (mensaje.isNotEmpty()) {\n        return mensaje\n    }\n    return \"Vacío\"\n}"
        )
    }
    var hasCustomFile by remember { mutableStateOf(false) }

    val presets = listOf(2500, 3700, 4500)
    var charLimit by remember { mutableIntStateOf(3700) }
    var charInput by remember { mutableStateOf("3700") }

    var selectedFormats by remember { mutableStateOf(setOf(ExportFormat.WEBP_LOSSLESS)) }
    var captureTheme by remember { mutableStateOf(CaptureTheme.DARK) }
    var fontOption by remember { mutableStateOf(FontOption.NORMAL) }

    var isProcessing by remember { mutableStateOf(false) }
    var progressCurrent by remember { mutableIntStateOf(0) }
    var progressTotal by remember { mutableIntStateOf(0) }
    var exportSummary by remember { mutableStateOf<ExportSummary?>(null) }
    var liveError by remember { mutableStateOf<String?>(null) }

    val chunks = remember(rawText, charLimit) {
        runCatching { CodeSnapEngine.splitContentIntoChunks(rawText, charLimit) }
            .onFailure { liveError = "Error al dividir texto: ${it.stackTraceToString()}" }
            .getOrDefault(emptyList())
    }

    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(chunks, captureTheme, fontOption, fileName) {
        val firstChunk = chunks.firstOrNull() ?: return@LaunchedEffect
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

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val name = queryFileName(context, uri)
                    val content = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                            ?: error("No se pudo leer el contenido del archivo")
                    }
                    if (content.isBlank()) error("El archivo seleccionado está vacío")
                    fileName = name
                    rawText = content
                    hasCustomFile = true
                    exportSummary = null
                    liveError = null
                }.onFailure {
                    liveError = "Fallo al cargar archivo: ${it.message}\n${it.stackTraceToString()}"
                }
            }
        }
    }

    Scaffold(containerColor = Color(0xFF000000)) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "CodeSnap Pro",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "Código a capturas nítidas sin cortes",
                        fontSize = 12.sp,
                        color = Color(0xFF9E9E9E)
                    )
                }
                Box(
                    modifier = Modifier
                        .background(Color(0xFF0D2818), RoundedCornerShape(20.dp))
                        .border(1.dp, Color(0xFF00E676), RoundedCornerShape(20.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("1080px HD", color = Color(0xFF00E676), fontSize = 11.sp, fontWeight = FontWeight.Bold)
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

            SectionCard(title = "1. Archivo Fuente") {
                Button(
                    onClick = { openDocLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF00E676),
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (hasCustomFile) "Cambiar archivo ($fileName)" else "Seleccionar archivo (.txt / código)",
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(8.dp))
                val lineCount = remember(rawText) { rawText.replace("\r\n", "\n").split("\n").size }
                Text(
                    text = "Archivo: $fileName • ${rawText.length} caracteres • $lineCount líneas • ${chunks.size} partes",
                    fontSize = 12.sp,
                    color = Color(0xFFBDBDBD)
                )
            }

            SectionCard(title = "2. Límite de Caracteres por Captura") {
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
                            label = { Text("%,d".format(preset)) },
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
                    label = { Text("Cantidad exacta (mín. 300)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF00E676),
                        unfocusedBorderColor = Color(0xFF262626)
                    )
                )
            }

            SectionCard(title = "3. Formatos de Salida (Selección Múltiple)") {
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

            SectionCard(title = "4. Apariencia y Lectura") {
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

    Scaffold(containerColor = Color(0xFF000000)) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "CodeSnap Pro",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "Código a capturas nítidas sin cortes",
                        fontSize = 12.sp,
                        color = Color(0xFF9E9E9E)
                    )
                }
                Box(
                    modifier = Modifier
                        .background(Color(0xFF0D2818), RoundedCornerShape(20.dp))
                        .border(1.dp, Color(0xFF00E676), RoundedCornerShape(20.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("1080px HD", color = Color(0xFF00E676), fontSize = 11.sp, fontWeight = FontWeight.Bold)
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

            SectionCard(title = "1. Archivo Fuente") {
                Button(
                    onClick = { openDocLauncher.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF00E676),
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (hasCustomFile) "Cambiar archivo ($fileName)" else "Seleccionar archivo (.txt / código)",
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(8.dp))
                val lineCount = remember(rawText) { rawText.replace("\r\n", "\n").split("\n").size }
                Text(
                    text = "Archivo: $fileName • ${rawText.length} caracteres • $lineCount líneas • ${chunks.size} partes",
                    fontSize = 12.sp,
                    color = Color(0xFFBDBDBD)
                )
            }

            SectionCard(title = "2. Límite de Caracteres por Captura") {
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
                            label = { Text("%,d".format(preset)) },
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
                    label = { Text("Cantidad exacta (mín. 300)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Color(0xFF00E676),
                        unfocusedBorderColor = Color(0xFF262626)
                    )
                )
            }

            SectionCard(title = "3. Formatos de Salida (Selección Múltiple)") {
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

            SectionCard(title = "4. Apariencia y Lectura") {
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
                }
            }

            SectionCard(title = "5. Vista Previa en Tiempo Real (Parte 1 de ${chunks.size})") {
                val bmp = previewBitmap
                if (bmp != null && !bmp.isRecycled) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 340.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, Color(0xFF262626), RoundedCornerShape(10.dp))
                            .verticalScroll(rememberScrollState())
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Vista previa Parte 1",
                            modifier = Modifier.fillMaxWidth(),
                            contentScale = ContentScale.FillWidth
                        )
                    }
                }
            }

            if (isProcessing) {
                SectionCard(title = "Procesando Capturas") {
                    Text(
                        text = "Generando parte $progressCurrent de $progressTotal...",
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
                    if (chunks.isEmpty()) {
                        liveError = "No hay contenido válido para generar capturas."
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
                                fontOption = fontOption
                            ) { cur, tot ->
                                progressCurrent = cur
                                progressTotal = tot
                            }
                        }.onSuccess { summary ->
                            exportSummary = summary
                            Toast.makeText(
                                context,
                                "Guardadas ${summary.totalFilesSaved} imágenes en Galería",
                                Toast.LENGTH_LONG
                            ).show()
                        }.onFailure { err ->
                            liveError = "Error al exportar capturas: ${err.message}\n${err.stackTraceToString()}"
                        }
                        isProcessing = false
                    }
                },
                enabled = !isProcessing,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF00E676),
                    contentColor = Color.Black
                ),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.Image, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Generar y Guardar ${chunks.size} Parte(s)",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }

            val summary = exportSummary
            if (summary != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF0D2016)),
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
                                text = "${summary.totalFilesSaved} archivo(s) guardados en ${summary.folderDisplay}",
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
            Spacer(Modifier.height(20.dp))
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

private fun queryFileName(context: Context, uri: Uri): String {
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (cursor.moveToFirst() && nameIndex >= 0) return cursor.getString(nameIndex) ?: "Archivo.txt"
    }
    return uri.lastPathSegment?.substringAfterLast("/") ?: "Archivo.txt"
}

private fun shareMultipleImages(context: Context, uris: List<Uri>) {
    if (uris.isEmpty()) return
    val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
        type = "image/*"
        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Compartir capturas de código"))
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
