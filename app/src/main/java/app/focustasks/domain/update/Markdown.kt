package app.focustasks.domain.update

/** The small part of Markdown that release notes use. */
sealed interface Block {
    data class Heading(val text: List<Span>) : Block
    data class Bullet(val text: List<Span>, val level: Int) : Block
    data class Paragraph(val text: List<Span>) : Block
}

data class Span(val text: String, val bold: Boolean = false, val italic: Boolean = false, val code: Boolean = false)

private val HEADING = Regex("""#{1,6}\s+(.*)""")
private val BULLET = Regex("""(\s*)(?:[-*+]|\d+\.)\s+(.*)""")

fun parseMarkdown(markdown: String): List<Block> {
    val blocks = mutableListOf<Block>()
    // Lines of the block being built: a paragraph or bullet continues until a blank line or a new block.
    val pending = StringBuilder()
    var level: Int? = null

    fun flush() {
        if (pending.isNotEmpty()) {
            val spans = parseSpans(pending.toString())
            blocks += level?.let { Block.Bullet(spans, it) } ?: Block.Paragraph(spans)
            pending.clear()
        }
        level = null
    }

    markdown.replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "").lines().forEach { raw ->
        val line = raw.trimEnd()
        val heading = HEADING.matchEntire(line.trim())
        val bullet = BULLET.matchEntire(line)
        when {
            line.isBlank() -> flush()
            heading != null -> {
                flush()
                blocks += Block.Heading(parseSpans(heading.groupValues[1]))
            }
            bullet != null -> {
                flush()
                level = (bullet.groupValues[1].length / 2).coerceAtMost(2)
                pending.append(bullet.groupValues[2])
            }
            else -> {
                if (pending.isNotEmpty()) pending.append(' ')
                pending.append(line.trim())
            }
        }
    }
    flush()
    return blocks
}

private val INLINE = Regex("""\*\*(.+?)\*\*|`([^`]+)`|(?<![\w*])\*([^*\s][^*]*)\*(?!\w)|\[([^\]]+)]\([^)]*\)""")

/** Bold, italic and code. Links keep only their text: the dialog must not lead anywhere unverified. */
fun parseSpans(text: String): List<Span> {
    val spans = mutableListOf<Span>()
    var from = 0
    INLINE.findAll(text).forEach { match ->
        if (match.range.first > from) spans += Span(text.substring(from, match.range.first))
        val (bold, code, italic, link) = match.destructured
        spans += when {
            bold.isNotEmpty() -> Span(bold, bold = true)
            code.isNotEmpty() -> Span(code, code = true)
            italic.isNotEmpty() -> Span(italic, italic = true)
            else -> Span(link)
        }
        from = match.range.last + 1
    }
    if (from < text.length) spans += Span(text.substring(from))
    return spans
}
