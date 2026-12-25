package org.stuvvion.stuverp.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily

/** Archivo de texto generado por el backend: se copia al portapapeles y se guarda con el nombre indicado. */
@Suppress("DEPRECATION") // LocalClipboardManager es la única API de portapapeles común a todas las plataformas sin expect/actual.
@Composable
fun CopyableFile(fileName: String, content: String) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(content) { mutableStateOf(false) }
    Column {
        Text(fileName, style = MaterialTheme.typography.titleSmall)
        OutlinedButton(onClick = { clipboard.setText(AnnotatedString(content)); copied = true }) { Text(if (copied) "Copiado" else "Copiar contenido") }
        Text("Pégalo en un editor de texto y guárdalo con ese nombre.", style = MaterialTheme.typography.bodySmall)
        SelectionContainer { Text(content.lineSequence().take(20).joinToString("\n"), style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
    }
}
