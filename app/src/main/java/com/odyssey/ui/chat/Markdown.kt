package com.odyssey.ui.chat

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Blok Markdown yang dikenali; sengaja sederhana dan tanpa pustaka tambahan. */
internal sealed interface MdBlock {
    data class Code(val lang: String, val code: String) : MdBlock
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Item(val indent: Int, val marker: String, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Table(val lines: List<String>) : MdBlock
    data class Para(val text: String) : MdBlock
    data object Rule : MdBlock
}

private val FENCE = Regex("^\\s{0,3}(`{3,}|~{3,})\\s*([^\\s`]*).*$")
private val HEADING = Regex("^\\s{0,3}(#{1,6})\\s+(.*?)\\s*#*\\s*$")
private val BULLET = Regex("^(\\s*)[-*+]\\s+(.*)$")
private val NUMBERED = Regex("^(\\s*)(\\d{1,3})[.)]\\s+(.*)$")
private val RULE = Regex("^\\s{0,3}([-*_])(\\s*\\1){2,}\\s*$")

internal fun parseMarkdown(text: String): List<MdBlock> {
    val out = mutableListOf<MdBlock>()
    val lines = text.replace("\r\n", "\n").split("\n")
    val para = mutableListOf<String>()
    fun flush() {
        if (para.isNotEmpty()) {
            out.add(MdBlock.Para(para.joinToString("\n")))
            para.clear()
        }
    }

    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val fence = FENCE.matchEntire(line)
        if (fence != null) {
            flush()
            val mark = fence.groupValues[1]
            val body = mutableListOf<String>()
            i++
            // Fence yang belum tertutup (jawaban masih mengalir) dianggap berlanjut sampai akhir teks.
            while (i < lines.size) {
                val t = lines[i].trim()
                if (t.isNotEmpty() && t.all { it == mark[0] } && t.length >= mark.length) break
                body.add(lines[i])
                i++
            }
            i++
            out.add(MdBlock.Code(fence.groupValues[2], body.joinToString("\n")))
            continue
        }
        val heading = HEADING.matchEntire(line)
        val bullet = BULLET.matchEntire(line)
        val numbered = NUMBERED.matchEntire(line)
        when {
            line.isBlank() -> flush()
            RULE.matches(line) -> { flush(); out.add(MdBlock.Rule) }
            heading != null -> { flush(); out.add(MdBlock.Heading(heading.groupValues[1].length, heading.groupValues[2])) }
            bullet != null -> {
                flush()
                out.add(MdBlock.Item(bullet.groupValues[1].length, "•", bullet.groupValues[2]))
            }
            numbered != null -> {
                flush()
                out.add(MdBlock.Item(numbered.groupValues[1].length, numbered.groupValues[2] + ".", numbered.groupValues[3]))
            }
            line.trimStart().startsWith(">") -> {
                flush()
                out.add(MdBlock.Quote(line.trimStart().removePrefix(">").trim()))
            }
            line.trimStart().startsWith("|") -> {
                flush()
                val last = out.lastOrNull()
                if (last is MdBlock.Table) out[out.lastIndex] = MdBlock.Table(last.lines + line.trim())
                else out.add(MdBlock.Table(listOf(line.trim())))
            }
            else -> para.add(line.trim())
        }
        i++
    }
    flush()
    return out
}

internal fun inlineMarkdown(text: String, codeBg: Color): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < text.length) {
        val c = text[i]
        when {
            c == '`' -> {
                val e = text.indexOf('`', i + 1)
                if (e > i + 1) {
                    withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg)) {
                        append(text.substring(i + 1, e))
                    }
                    i = e + 1
                } else { append(c); i++ }
            }
            text.startsWith("**", i) -> {
                val e = text.indexOf("**", i + 2)
                if (e > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(inlineMarkdown(text.substring(i + 2, e), codeBg)) }
                    i = e + 2
                } else { append("**"); i += 2 }
            }
            text.startsWith("~~", i) -> {
                val e = text.indexOf("~~", i + 2)
                if (e > i + 2) {
                    withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(inlineMarkdown(text.substring(i + 2, e), codeBg)) }
                    i = e + 2
                } else { append("~~"); i += 2 }
            }
            c == '*' && i + 1 < text.length && text[i + 1] != ' ' -> {
                val e = text.indexOf('*', i + 1)
                if (e > i + 1 && text[e - 1] != ' ') {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(inlineMarkdown(text.substring(i + 1, e), codeBg)) }
                    i = e + 1
                } else { append(c); i++ }
            }
            c == '[' -> {
                val mid = text.indexOf("](", i + 1)
                val end = if (mid > 0) text.indexOf(')', mid + 2) else -1
                if (mid > i + 1 && end > mid) {
                    withStyle(SpanStyle(textDecoration = TextDecoration.Underline)) { append(text.substring(i + 1, mid)) }
                    i = end + 1
                } else { append(c); i++ }
            }
            else -> { append(c); i++ }
        }
    }
}

private fun isHtml(lang: String, code: String): Boolean {
    val l = lang.lowercase()
    if (l == "html" || l == "htm" || l == "svg") return true
    if (l.isEmpty()) {
        val head = code.trimStart().take(200).lowercase()
        return head.startsWith("<!doctype html") || head.startsWith("<html")
    }
    return false
}

internal fun extensionFor(lang: String): String = when (lang.lowercase()) {
    "kotlin", "kt" -> "kt"
    "java" -> "java"
    "python", "py" -> "py"
    "javascript", "js" -> "js"
    "typescript", "ts" -> "ts"
    "html", "htm" -> "html"
    "svg" -> "svg"
    "css" -> "css"
    "json" -> "json"
    "xml" -> "xml"
    "yaml", "yml" -> "yml"
    "sql" -> "sql"
    "bash", "sh", "shell" -> "sh"
    "c" -> "c"
    "cpp", "c++" -> "cpp"
    "csharp", "cs" -> "cs"
    "go" -> "go"
    "rust", "rs" -> "rs"
    "php" -> "php"
    "markdown", "md" -> "md"
    "" -> "txt"
    else -> lang.lowercase().filter { it.isLetterOrDigit() }.take(6).ifEmpty { "txt" }
}

/**
 * Menampilkan teks Markdown. [onPreview] menerima HTML untuk dibuka di sandbox,
 * [onSave] menerima nama berkas yang disarankan dan isinya untuk disimpan pengguna.
 */
@Composable
internal fun MarkdownText(
    text: String,
    onPreview: (String) -> Unit,
    onSave: (String, String) -> Unit
) {
    val blocks = remember(text) { parseMarkdown(text) }
    val codeBg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEach { b ->
            when (b) {
                is MdBlock.Heading -> Text(
                    inlineMarkdown(b.text, codeBg),
                    style = when (b.level) {
                        1 -> MaterialTheme.typography.titleLarge
                        2 -> MaterialTheme.typography.titleMedium
                        else -> MaterialTheme.typography.titleSmall
                    },
                    fontWeight = FontWeight.Bold
                )
                is MdBlock.Para -> Text(inlineMarkdown(b.text, codeBg))
                is MdBlock.Item -> Row(Modifier.padding(start = (8 + b.indent * 4).dp)) {
                    Text(b.marker, modifier = Modifier.width(24.dp))
                    Text(inlineMarkdown(b.text, codeBg), modifier = Modifier.weight(1f))
                }
                is MdBlock.Quote -> Row(Modifier.padding(start = 4.dp).height(IntrinsicSize.Min)) {
                    Box(
                        Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(inlineMarkdown(b.text, codeBg), fontStyle = FontStyle.Italic)
                }
                MdBlock.Rule -> HorizontalDivider()
                is MdBlock.Table -> Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = codeBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        b.lines.joinToString("\n"),
                        style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(8.dp)
                    )
                }
                is MdBlock.Code -> BlokKode(b.lang, b.code, onPreview, onSave)
            }
        }
    }
}

@Composable
private fun BlokKode(
    lang: String,
    code: String,
    onPreview: (String) -> Unit,
    onSave: (String, String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 2.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
            ) {
                Text(
                    lang.ifEmpty { "kode" },
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f)
                )
                if (isHtml(lang, code)) {
                    TextButton(onClick = {
                        onPreview(
                            if (lang.equals("svg", true)) "<!doctype html><meta name=viewport content=\"width=device-width\"><body style=\"margin:0\">$code</body>"
                            else code
                        )
                    }) { Text("Pratinjau") }
                }
                TextButton(onClick = {
                    clipboard.setText(AnnotatedString(code))
                    Toast.makeText(context, "Kode disalin", Toast.LENGTH_SHORT).show()
                }) { Text("Salin") }
                TextButton(onClick = { onSave("kode.${extensionFor(lang)}", code) }) { Text("Simpan") }
            }
            Text(
                code,
                style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
            )
        }
    }
}
