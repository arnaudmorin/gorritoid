package fr.amorin.gorritoid.ui

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.amorin.gorritoid.data.ChangeInfo
import fr.amorin.gorritoid.data.LabelInfo
import fr.amorin.gorritoid.data.voteExtremes

@Composable
fun GorritoidTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

object Palette {
    val green @Composable get() = if (isSystemInDarkTheme()) Color(0xFF7BD88F) else Color(0xFF1E7B34)
    val red @Composable get() = if (isSystemInDarkTheme()) Color(0xFFFF7B72) else Color(0xFFC62828)
    val yellow @Composable get() = if (isSystemInDarkTheme()) Color(0xFFE5C07B) else Color(0xFF9A6700)
    val muted @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
    val addedBg @Composable get() = if (isSystemInDarkTheme()) Color(0x3329A745) else Color(0x2229A745)
    val removedBg @Composable get() = if (isSystemInDarkTheme()) Color(0x33E5534B) else Color(0x22E5534B)
}

/** One of four colours for a relation chain, from its slot in the list (or any stable number). */
@Composable
fun chainColor(slot: Int): Color {
    val dark = isSystemInDarkTheme()
    val colors = if (dark) listOf(Color(0xFF79B8FF), Color(0xFFD2A8FF), Color(0xFFFFAB70), Color(0xFF56D4DD))
    else listOf(Color(0xFF1F6FEB), Color(0xFF8250DF), Color(0xFFBC4C00), Color(0xFF0E7C86))
    return colors[Math.floorMod(slot, colors.size)]
}

val Mono = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp)

@Composable
fun voteColor(v: Int) = when {
    v > 0 -> Palette.green
    v < 0 -> Palette.red
    else -> Palette.muted
}

fun signed(v: Int) = if (v > 0) "+$v" else v.toString()

/** "+2-1" for a +2 alongside a -1; bold when a vote is at the label's limit. */
@Composable
fun VoteCell(name: String, label: LabelInfo?) {
    val (min, max) = label?.let(::voteExtremes) ?: (0 to 0)
    val text = buildAnnotatedString {
        append(name)
        append(" ")
        if (max > 0) withStyleOf(Palette.green, label?.approved != null) { append("+$max") }
        if (min < 0) withStyleOf(Palette.red, label?.rejected != null) { append("$min") }
        if (max == 0 && min == 0) withStyleOf(Palette.muted, false) { append("·") }
    }
    Text(text, style = MaterialTheme.typography.labelMedium, color = Palette.muted)
}

private inline fun AnnotatedString.Builder.withStyleOf(color: Color, bold: Boolean, block: AnnotatedString.Builder.() -> Unit) {
    val i = pushStyle(SpanStyle(color = color, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal))
    block()
    pop(i)
}

@Composable
fun Badge(text: String, color: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = Modifier
            .background(color.copy(alpha = 0.14f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
fun StatusBadge(c: ChangeInfo) = when {
    c.status == "MERGED" -> Badge("merged", Palette.green)
    c.status == "ABANDONED" -> Badge("abandoned", Palette.red)
    c.workInProgress -> Badge("wip", Palette.yellow)
    c.submittable -> Badge("ready", Palette.green)
    else -> Badge("open", Palette.muted)
}

private val urlPattern = Regex("""https?://[^\s<>"')\]]+""")

/** Text with its URLs tappable. */
@Composable
fun LinkText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    color: Color = Color.Unspecified,
    softWrap: Boolean = true,
) {
    val linkStyle = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline))
    val annotated = remember(text, linkStyle) {
        buildAnnotatedString {
            var last = 0
            for (m in urlPattern.findAll(text)) {
                append(text.substring(last, m.range.first))
                withLink(LinkAnnotation.Url(m.value, linkStyle)) { append(m.value) }
                last = m.range.last + 1
            }
            append(text.substring(last))
        }
    }
    Text(annotated, modifier = modifier, style = style, color = color, softWrap = softWrap)
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(top = 20.dp, bottom = 6.dp),
    )
}

@Composable
fun ErrorText(text: String, modifier: Modifier = Modifier) {
    Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = modifier.padding(16.dp))
}

/** What the composer dialog posts. */
data class ComposeRequest(
    val title: String,
    val subtitle: String? = null,
    val initial: String = "",
    val withResolve: Boolean = false,
    val resolved: Boolean = false,
    val onSend: (text: String, resolved: Boolean) -> Unit,
)

@Composable
fun ComposeDialog(req: ComposeRequest, onDismiss: () -> Unit) {
    var text by remember(req) { mutableStateOf(req.initial) }
    var resolved by remember(req) { mutableStateOf(req.resolved) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(req) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(req.title) },
        text = {
            Column {
                req.subtitle?.let {
                    Text(it, style = Mono, color = Palette.muted, maxLines = 3, modifier = Modifier.padding(bottom = 8.dp))
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp).focusRequester(focus),
                )
                if (req.withResolve) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = resolved, onCheckedChange = { resolved = it })
                        Text("Resolved")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = {
                req.onSend(text.trim(), resolved)
                onDismiss()
            }) { Text("Send") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun Gap(w: Int = 8) = Spacer(Modifier.width(w.dp))

@Composable
fun Centered(content: @Composable () -> Unit) =
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { content() }

val rowGap = Arrangement.spacedBy(8.dp)

data class CodeStyle(val text: TextStyle, val gutterIndent: TextUnit)

/**
 * [Mono] scaled down, never up, so that [gutter] + [columns] characters fit
 * in [widthPx]; [CodeStyle.gutterIndent] is the gutter's width.
 */
@Composable
fun rememberCodeStyle(widthPx: Int, columns: Int, gutter: Int = 0): CodeStyle {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(widthPx, columns, gutter, density) {
        val probe = "0".repeat(100)
        val charPx = measurer.measure(probe, Mono, softWrap = false).size.width / probe.length.toFloat()
        val scale = (widthPx / (charPx * (gutter + columns))).coerceAtMost(1f)
        val size = Mono.fontSize * scale
        CodeStyle(
            text = Mono.copy(fontSize = size, lineHeight = size * 1.3f),
            gutterIndent = with(density) { (charPx * scale * gutter).toSp() },
        )
    }
}
