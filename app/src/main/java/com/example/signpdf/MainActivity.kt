package com.example.signpdf

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.*
import androidx.documentfile.provider.DocumentFile
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

data class SignatureItem(val name: String, val file: File)
data class PageState(
    val pageIndex: Int,
    var bitmap: Bitmap? = null,
    var signature: Bitmap? = null,
    var x: Float = .5f,
    var y: Float = .85f,
    var scale: Float = .22f,
    var rotation: Float = 0f
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PDFBoxResourceLoader.init(applicationContext)
        setContent { SignPdfV2(this) }
    }
}

@Composable
private fun SignPdfV2(context: Context) {
    var pdfUri by remember { mutableStateOf<Uri?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var currentPage by remember { mutableIntStateOf(0) }
    var pageStates by remember { mutableStateOf(listOf<PageState>()) }
    var signatures by remember { mutableStateOf(loadSignatures(context)) }
    var showLibrary by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }

    val pdfPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}
            pdfUri = uri
            pageCount = getPageCount(context, uri)
            currentPage = 0
            pageStates = (0 until pageCount).map { PageState(it) }
            pageStates = renderPageState(context, uri, pageStates, 0)
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            context.contentResolver.openInputStream(uri)?.use { input ->
                BitmapFactory.decodeStream(input)
            }?.let { original ->
                val cleaned = removeWhiteBackground(original)
                val dir = File(context.filesDir, "signatures").apply { mkdirs() }
                val file = File(dir, "signature_${System.currentTimeMillis()}.png")
                FileOutputStream(file).use {
                    cleaned.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                signatures = loadSignatures(context)
            }
        }
    }

    val state = pageStates.getOrNull(currentPage)

    MaterialTheme {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Sign PDF") },
                    navigationIcon = {
                        if (pdfUri != null) {
                            TextButton(onClick = {
                                pdfUri = null
                                pageStates = emptyList()
                                pageCount = 0
                            }) { Text("Close") }
                        }
                    },
                    actions = {
                        if (pdfUri != null) {
                            TextButton(
                                enabled = pageStates.any { it.signature != null },
                                onClick = { showSaveDialog = true }
                            ) { Text("Save") }
                        }
                    }
                )
            }
        ) { padding ->
            if (pdfUri == null) {
                Column(
                    Modifier.fillMaxSize().padding(padding).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Button(
                        onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                        Modifier.fillMaxWidth()
                    ) { Text("Open PDF") }
                    OutlinedButton(
                        onClick = { showLibrary = true },
                        Modifier.fillMaxWidth()
                    ) { Text("My signatures (${signatures.size})") }
                    Text(
                        "Sign PDFs privately on your phone. Signatures are stored locally.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            } else if (state != null) {
                Column(
                    Modifier.fillMaxSize().padding(padding),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "Page ${currentPage + 1} of $pageCount",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(8.dp)
                    )

                    Box(
                        Modifier.weight(1f).fillMaxWidth()
                            .background(Color(0xFFE5E5E5))
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        state.bitmap?.let { pageBitmap ->
                            BoxWithConstraints(Modifier.fillMaxSize()) {
                                val availableW = maxWidth.value
                                val availableH = maxHeight.value
                                val aspect = pageBitmap.width.toFloat() / pageBitmap.height
                                val displayW: Float
                                val displayH: Float
                                if (availableW / availableH < aspect) {
                                    displayW = availableW
                                    displayH = displayW / aspect
                                } else {
                                    displayH = availableH
                                    displayW = displayH * aspect
                                }

                                Box(
                                    Modifier.width(displayW.dp).height(displayH.dp)
                                ) {
                                    Image(
                                        pageBitmap.asImageBitmap(),
                                        contentDescription = "PDF page",
                                        contentScale = ContentScale.FillBounds,
                                        modifier = Modifier.fillMaxSize()
                                    )

                                    state.signature?.let { sig ->
                                        val sigW = displayW * state.scale
                                        val sigH = sigW * sig.height / sig.width.toFloat()
                                        Image(
                                            sig.asImageBitmap(),
                                            contentDescription = "Signature",
                                            modifier = Modifier
                                                .width(sigW.dp).height(sigH.dp)
                                                .offset(
                                                    x = (displayW * state.x - sigW / 2).dp,
                                                    y = (displayH * state.y - sigH / 2).dp
                                                )
                                                .pointerInput(currentPage) {
                                                    detectTransformGestures { _, pan, zoom, rotation ->
                                                        state.x = (state.x + pan.x / size.width)
                                                            .coerceIn(0.02f, .98f)
                                                        state.y = (state.y + pan.y / size.height)
                                                            .coerceIn(0.02f, .98f)
                                                        state.scale = (state.scale * zoom)
                                                            .coerceIn(.05f, .7f)
                                                        state.rotation += rotation
                                                    }
                                                }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            enabled = currentPage > 0,
                            onClick = {
                                currentPage--
                                pageStates = renderPageState(context, pdfUri!!, pageStates, currentPage)
                            },
                            Modifier.weight(1f)
                        ) { Text("‹ Previous") }

                        Button(
                            onClick = { showLibrary = true },
                            Modifier.weight(1f)
                        ) { Text("Signature") }

                        OutlinedButton(
                            enabled = currentPage < pageCount - 1,
                            onClick = {
                                currentPage++
                                pageStates = renderPageState(context, pdfUri!!, pageStates, currentPage)
                            },
                            Modifier.weight(1f)
                        ) { Text("Next ›") }
                    }
                    Text(
                        "Drag = move • pinch = resize • two-finger twist = rotate",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(6.dp)
                    )
                }
            }
        }

        if (showLibrary) {
            AlertDialog(
                onDismissRequest = { showLibrary = false },
                title = { Text("My signatures") },
                text = {
                    Column {
                        Button(onClick = { imagePicker.launch("image/*") }) {
                            Text("+ Add signature")
                        }
                        LazyColumn(Modifier.heightIn(max = 360.dp)) {
                            itemsIndexed(signatures) { _, item ->
                                Row(
                                    Modifier.fillMaxWidth().clickable {
                                        val b = BitmapFactory.decodeFile(item.file.absolutePath)
                                        if (b != null && state != null) {
                                            state.signature = b
                                            state.x = .5f
                                            state.y = .85f
                                            state.scale = .22f
                                            state.rotation = 0f
                                        }
                                        showLibrary = false
                                    }.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    BitmapFactory.decodeFile(item.file.absolutePath)?.let {
                                        Image(it.asImageBitmap(), null, Modifier.size(90.dp, 45.dp))
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Text(item.name)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showLibrary = false }) { Text("Close") }
                }
            )
        }

        if (showSaveDialog && pdfUri != null) {
            AlertDialog(
                onDismissRequest = { showSaveDialog = false },
                title = { Text("Save signed PDF") },
                text = { Text("Choose where to save the signed copy. The original PDF is not modified.") },
                confirmButton = {
                    TextButton(onClick = {
                        showSaveDialog = false
                        exportSignedPdf(context, pdfUri!!, pageStates) { file ->
                            shareFile(context, file)
                        }
                    }) { Text("Save & Share") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showSaveDialog = false
                        exportSignedPdf(context, pdfUri!!, pageStates, null)
                    }) { Text("Save") }
                }
            )
        }
    }
}

private fun loadSignatures(context: Context): List<SignatureItem> {
    val dir = File(context.filesDir, "signatures")
    if (!dir.exists()) return emptyList()
    return dir.listFiles()?.filter { it.extension.lowercase() == "png" }
        ?.sortedByDescending { it.lastModified() }
        ?.mapIndexed { i, f -> SignatureItem("Signature ${i + 1}", f) }
        ?: emptyList()
}

private fun getPageCount(context: Context, uri: Uri): Int {
    return try {
        val fd = context.contentResolver.openFileDescriptor(uri, "r") ?: return 0
        val renderer = PdfRenderer(fd)
        val count = renderer.pageCount
        renderer.close()
        fd.close()
        count
    } catch (_: Exception) { 0 }
}

private fun renderPageState(
    context: Context, uri: Uri, states: List<PageState>, index: Int
): List<PageState> {
    if (index !in states.indices || states[index].bitmap != null) return states
    try {
        val fd = context.contentResolver.openFileDescriptor(uri, "r") ?: return states
        val renderer = PdfRenderer(fd)
        val page = renderer.openPage(index)
        val scale = 2f
        val bitmap = Bitmap.createBitmap(
            (page.width * scale).toInt(),
            (page.height * scale).toInt(),
            Bitmap.Config.ARGB_8888
        )
        bitmap.eraseColor(android.graphics.Color.WHITE)
        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        page.close()
        renderer.close()
        fd.close()
        val copy = states.toMutableList()
        copy[index].bitmap = bitmap
        return copy
    } catch (_: Exception) { return states }
}

private fun removeWhiteBackground(src: Bitmap): Bitmap {
    val out = src.copy(Bitmap.Config.ARGB_8888, true)
    val pixels = IntArray(out.width * out.height)
    out.getPixels(pixels, 0, out.width, 0, 0, out.width, out.height)
    for (i in pixels.indices) {
        val c = pixels[i]
        val r = android.graphics.Color.red(c)
        val g = android.graphics.Color.green(c)
        val b = android.graphics.Color.blue(c)
        val minChannel = min(r, min(g, b))
        val whiteness = minChannel / 255f
        if (whiteness > .88f) {
            val alpha = ((1f - (whiteness - .88f) / .12f).coerceIn(0f, 1f) * 255).toInt()
            pixels[i] = android.graphics.Color.argb(alpha, r, g, b)
        }
    }
    out.setPixels(pixels, 0, out.width, 0, 0, out.width, out.height)
    return out
}

private fun exportSignedPdf(
    context: Context,
    uri: Uri,
    states: List<PageState>,
    afterSave: ((File) -> Unit)? = null
) {
    try {
        val input = context.contentResolver.openInputStream(uri) ?: return
        val document = PDDocument.load(input)
        input.close()

        for (i in states.indices) {
            val state = states[i]
            val signature = state.signature ?: continue
            if (i >= document.numberOfPages) continue

            val page = document.getPage(i)
            val pageWidth = page.mediaBox.width
            val pageHeight = page.mediaBox.height

            // Signature sizing is expressed as a fraction of the page width.
            val sigWidth = pageWidth * state.scale
            val sigHeight = sigWidth * signature.height / signature.width.toFloat()
            val x = pageWidth * state.x - sigWidth / 2f
            val yTop = pageHeight * state.y - sigHeight / 2f
            val y = pageHeight - yTop - sigHeight

            val pdImage = LosslessFactory.createFromImage(document, signature)
            val content = PDPageContentStream(
                document, page, PDPageContentStream.AppendMode.APPEND, true, true
            )
            content.saveGraphicsState()

            if (state.rotation != 0f) {
                val radians = Math.toRadians(state.rotation.toDouble())
                val centerX = pageWidth * state.x
                val centerY = y + sigHeight / 2f
                val cos = kotlin.math.cos(radians).toFloat()
                val sin = kotlin.math.sin(radians).toFloat()
                val a = cos
                val b = sin
                val c = -sin
                val d = cos
                val e = centerX - (a * centerX + c * centerY)
                val f = centerY - (b * centerX + d * centerY)
                content.transform(com.tom_roush.pdfbox.util.Matrix(a, b, c, d, e, f))
            }

            content.drawImage(pdImage, x, y, sigWidth, sigHeight)
            content.restoreGraphicsState()
            content.close()
        }

        val dir = File(context.getExternalFilesDir(null), "SignedPDFs").apply { mkdirs() }
        val file = File(dir, "signed_${System.currentTimeMillis()}.pdf")
        document.save(file)
        document.close()

        (context as? Activity)?.runOnUiThread {
            android.widget.Toast.makeText(
                context, "Signed PDF saved", android.widget.Toast.LENGTH_LONG
            ).show()
            afterSave?.invoke(file)
        }
    } catch (e: Exception) {
        (context as? Activity)?.runOnUiThread {
            android.widget.Toast.makeText(
                context, "Could not save PDF: ${e.message}",
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }
}

private fun shareFile(context: Context, file: File) {
    val uri = androidx.core.content.FileProvider.getUriForFile(
        context, "${context.packageName}.fileprovider", file
    )
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "application/pdf"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Share signed PDF"))
}
