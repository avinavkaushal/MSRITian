package dev.msritian.ui

import android.content.ClipData
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.content.FileProvider
import dev.msritian.R
import kotlinx.coroutines.*
import java.io.File

@Composable
internal fun ReaderIcon(icon: Int, label: String, tint: Color = LocalContentColor.current, action: () -> Unit) {
    IconButton(onClick = action) { Icon(painterResource(icon), label, tint = tint) }
}

internal data class PdfExportActions(val save: () -> Unit, val share: () -> Unit)

@Composable
internal fun rememberPdfExportActions(file: File, displayName: String): PdfExportActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun notify(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) scope.launch {
            val success = withContext(Dispatchers.IO) {
                runCatching {
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { out ->
                        file.inputStream().use { it.copyTo(out) }
                    }
                }.isSuccess
            }
            notify(if (success) "PDF saved" else "Couldn’t save PDF")
        }
    }
    return PdfExportActions(save = {
        runCatching { save.launch(displayName) }.onFailure { notify("File picker unavailable") }
    }, share = {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.syllabus", file, displayName)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(displayName, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "Share PDF"))
        }.onFailure { notify("Couldn’t share this PDF") }
    })
}

@Composable
internal fun rememberOpenPdfWith(file: File): () -> Unit {
    val context = LocalContext.current
    return remember(context, file) { {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.syllabus", file)
            val view = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(view, "Open PDF with"))
        }.onFailure { Toast.makeText(context, "No PDF reader available", Toast.LENGTH_SHORT).show() }
    } }
}

internal fun pdfExportName(title: String): String {
    val name = title.take(72).replace(Regex("""[\p{Cntrl}/\\:*?"<>|]"""), "-").trim(' ', '.')
        .ifBlank { "Question paper" }
    return if (name.endsWith(".pdf", ignoreCase = true)) name else "$name.pdf"
}

@Composable
internal fun PageJump(count: Int, dismiss: () -> Unit, go: (Int) -> Unit) {
    var input by remember { mutableStateOf("") }
    val number = input.toIntOrNull() ?: 0
    val digits = count.toString().length
    GroupedSheet("Go to page", dismiss = dismiss, closeLabel = "Cancel", action = "Go",
        actionEnabled = number in 1..count, onAction = { go(number) }, hideBeforeAction = true,
    ) {
        SheetGroup {
            SheetField(input, { input = it.filter(Char::isDigit).take(digits) }, "Page 1–$count",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
    }
}
