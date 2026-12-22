package com.shunno.app.ui

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.LeadingMarginSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.TypefaceSpan
import android.text.style.URLSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.shunno.app.R
import com.shunno.app.data.Message

class MessagesAdapter : RecyclerView.Adapter<MessagesAdapter.Holder>() {

    private val items = ArrayList<Message>()

    fun submit(newItems: List<Message>) {
        items.clear()
        items.addAll(newItems)
        notifyDataSetChanged()
    }

    override fun getItemViewType(position: Int): Int =
        if (items[position].role == "user") TYPE_USER else TYPE_ASSISTANT

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val layout = if (viewType == TYPE_USER) {
            R.layout.item_message_user
        } else {
            R.layout.item_message_assistant
        }
        val view = LayoutInflater.from(parent.context).inflate(layout, parent, false)
        return Holder(view)
    }

    override fun onBindViewHolder(holder: Holder, position: Int) {
        holder.bind(items[position])
    }

    override fun getItemCount(): Int = items.size

    class Holder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val messageText: TextView = itemView.findViewById(R.id.messageText)
        private val searchBadge: View? = itemView.findViewById(R.id.searchBadge)

        fun bind(item: Message) {
            if (item.role == "user") {
                messageText.text = item.content
                searchBadge?.visibility = View.GONE
            } else {
                messageText.text = MarkdownRenderer(itemView.context).render(item.content)
                messageText.movementMethod = LinkMovementMethod.getInstance()
                messageText.highlightColor = Color.TRANSPARENT
                searchBadge?.visibility = if (item.usedSearch) View.VISIBLE else View.GONE
            }
        }
    }

    private companion object {
        const val TYPE_USER = 0
        const val TYPE_ASSISTANT = 1
    }
}

/**
 * Small Markdown renderer for chat replies. It uses Android text spans only,
 * so it adds no new library and keeps the bubble style unchanged.
 */
private class MarkdownRenderer(context: Context) {
    // Colors come from the SHUNNO web palette so day and night mode both match.
    private val codeBg = ContextCompat.getColor(context, R.color.shunno_code_bg)
    private val codeText = ContextCompat.getColor(context, R.color.shunno_code_text)
    private val preBg = ContextCompat.getColor(context, R.color.shunno_pre_bg)
    private val link = ContextCompat.getColor(context, R.color.shunno_link)
    private val divider = ContextCompat.getColor(context, R.color.shunno_divider)
    private val spanFlags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
    private val density = context.resources.displayMetrics.density

    private enum class BlockType { PARAGRAPH, HEADING, BULLET, NUMBERED, CODE, QUOTE, DIVIDER }

    private data class Block(
        val type: BlockType,
        val text: String = "",
        val level: Int = 0,
        val marker: String = "",
        val depth: Int = 0
    )

    private val HEADING = Regex("^\\s{0,3}(#{1,6})\\s*(.*?)(?:\\s+#+)?\\s*$")
    private val BULLET = Regex("^([ \\t]*)([-*+•])\\s+(.*)$")
    private val BULLET_NO_SPACE = Regex("^([ \\t]*)(•)\\s*(.*)$")
    private val NUMBERED = Regex("^([ \\t]*)(\\d+)[.)]\\s+(.*)$")
    private val QUOTE = Regex("^\\s*>+\\s?(.*)$")
    private val DIVIDER_LINE = Regex("^\\s{0,3}([-*_])(?:\\s*\\1){2,}\\s*$")

    fun render(source: String): CharSequence {
        val normalized = source.replace("\r\n", "\n").replace('\r', '\n').trim()
        if (normalized.isEmpty()) return ""

        val blocks = parseBlocks(normalized)
        val out = SpannableStringBuilder()
        var previous: Block? = null

        for (block in blocks) {
            if (out.isNotEmpty()) {
                val tight = (previous?.isList() == true && block.isList()) ||
                    (previous?.type == BlockType.QUOTE && block.type == BlockType.QUOTE)
                out.append(if (tight) "\n" else "\n\n")
            }

            when (block.type) {
                BlockType.PARAGRAPH -> appendInline(block.text, out)

                BlockType.HEADING -> {
                    val start = out.length
                    appendInline(block.text, out)
                    if (out.length > start) {
                        out.setSpan(
                            RelativeSizeSpan(headingScale(block.level)),
                            start,
                            out.length,
                            spanFlags
                        )
                        out.setSpan(
                            StyleSpan(Typeface.BOLD),
                            start,
                            out.length,
                            spanFlags
                        )
                    }
                }

                BlockType.BULLET, BlockType.NUMBERED -> {
                    val start = out.length
                    out.append(block.marker).append("  ")
                    val markerEnd = out.length
                    out.setSpan(
                        StyleSpan(Typeface.BOLD),
                        start,
                        markerEnd,
                        spanFlags
                    )
                    out.setSpan(
                        ForegroundColorSpan(codeText),
                        start,
                        markerEnd,
                        spanFlags
                    )
                    appendInline(block.text, out)
                    val first = ((4 + block.depth * 14) * density).toInt()
                    val rest = ((24 + block.depth * 14) * density).toInt()
                    out.setSpan(
                        LeadingMarginSpan.Standard(first, rest),
                        start,
                        out.length,
                        spanFlags
                    )
                }

                BlockType.CODE -> {
                    val start = out.length
                    out.append(block.text)
                    if (out.length > start) {
                        out.setSpan(
                            TypefaceSpan("monospace"),
                            start,
                            out.length,
                            spanFlags
                        )
                        out.setSpan(
                            RelativeSizeSpan(0.9f),
                            start,
                            out.length,
                            spanFlags
                        )
                        out.setSpan(
                            ForegroundColorSpan(codeText),
                            start,
                            out.length,
                            spanFlags
                        )
                        out.setSpan(
                            BackgroundColorSpan(preBg),
                            start,
                            out.length,
                            spanFlags
                        )
                        val inset = (8 * density).toInt()
                        out.setSpan(
                            LeadingMarginSpan.Standard(inset),
                            start,
                            out.length,
                            spanFlags
                        )
                    }
                }

                BlockType.QUOTE -> {
                    val start = out.length
                    out.append("│  ")
                    val textStart = out.length
                    appendInline(block.text, out)
                    out.setSpan(
                        ForegroundColorSpan(divider),
                        start,
                        textStart,
                        spanFlags
                    )
                    if (out.length > textStart) {
                        out.setSpan(
                            StyleSpan(Typeface.ITALIC),
                            textStart,
                            out.length,
                            spanFlags
                        )
                    }
                    val first = (4 * density).toInt()
                    val rest = (18 * density).toInt()
                    out.setSpan(
                        LeadingMarginSpan.Standard(first, rest),
                        start,
                        out.length,
                        spanFlags
                    )
                }

                BlockType.DIVIDER -> {
                    val start = out.length
                    out.append("────────────")
                    out.setSpan(
                        ForegroundColorSpan(divider),
                        start,
                        out.length,
                        spanFlags
                    )
                    out.setSpan(
                        RelativeSizeSpan(0.85f),
                        start,
                        out.length,
                        spanFlags
                    )
                }
            }

            previous = block
        }

        return out
    }

    private fun Block.isList(): Boolean =
        type == BlockType.BULLET || type == BlockType.NUMBERED

    private fun headingScale(level: Int): Float = when (level) {
        1 -> 1.4f
        2 -> 1.26f
        3 -> 1.14f
        else -> 1.08f
    }

    private fun parseBlocks(source: String): List<Block> {
        val lines = source.split('\n')
        val blocks = ArrayList<Block>()
        var index = 0

        while (index < lines.size) {
            val line = lines[index]
            val trimmed = line.trim()

            if (trimmed.isEmpty()) {
                index++
                continue
            }

            if (trimmed.startsWith("```")) {
                index++
                val code = StringBuilder()
                while (index < lines.size && !lines[index].trim().startsWith("```")) {
                    if (code.isNotEmpty()) code.append('\n')
                    code.append(lines[index].trimEnd())
                    index++
                }
                if (index < lines.size) index++
                val codeText = code.toString().trim('\n')
                if (codeText.isNotEmpty()) {
                    blocks.add(Block(BlockType.CODE, text = codeText))
                }
                continue
            }

            if (DIVIDER_LINE.matches(line)) {
                blocks.add(Block(BlockType.DIVIDER))
                index++
                continue
            }

            val heading = HEADING.matchEntire(line)
            if (heading != null) {
                val level = heading.groupValues[1].length
                val title = heading.groupValues[2].trim()
                if (title.isNotEmpty()) {
                    blocks.add(Block(BlockType.HEADING, text = title, level = level))
                }
                index++
                continue
            }

            val bullet = BULLET.matchEntire(line) ?: BULLET_NO_SPACE.matchEntire(line)
            if (bullet != null) {
                val indent = bullet.groupValues[1].length
                val text = bullet.groupValues[3].trim()
                if (text.isNotEmpty()) {
                    blocks.add(
                        Block(
                            BlockType.BULLET,
                            text = text,
                            marker = "•",
                            depth = (indent / 2).coerceAtMost(3)
                        )
                    )
                }
                index++
                continue
            }

            val numbered = NUMBERED.matchEntire(line)
            if (numbered != null) {
                val indent = numbered.groupValues[1].length
                val text = numbered.groupValues[3].trim()
                if (text.isNotEmpty()) {
                    blocks.add(
                        Block(
                            BlockType.NUMBERED,
                            text = text,
                            marker = numbered.groupValues[2] + ".",
                            depth = (indent / 2).coerceAtMost(3)
                        )
                    )
                }
                index++
                continue
            }

            val quote = QUOTE.matchEntire(line)
            if (quote != null) {
                val text = quote.groupValues[1].trim()
                if (text.isNotEmpty()) {
                    blocks.add(Block(BlockType.QUOTE, text = text))
                }
                index++
                continue
            }

            val paragraph = StringBuilder()
            while (index < lines.size) {
                val current = lines[index]
                if (current.trim().isEmpty() || isBlockStart(current)) break
                if (paragraph.isNotEmpty()) paragraph.append('\n')
                paragraph.append(current.trim())
                index++
            }
            if (paragraph.isNotEmpty()) {
                blocks.add(Block(BlockType.PARAGRAPH, text = paragraph.toString()))
            }
        }

        return blocks
    }

    private fun isBlockStart(line: String): Boolean {
        val trimmed = line.trim()
        return trimmed.startsWith("```") ||
            DIVIDER_LINE.matches(line) ||
            HEADING.matches(line) ||
            BULLET.matches(line) ||
            BULLET_NO_SPACE.matches(line) ||
            NUMBERED.matches(line) ||
            QUOTE.matches(line)
    }

    private fun appendInline(source: String, out: SpannableStringBuilder) {
        var index = 0
        while (index < source.length) {
            val c = source[index]
            index = when {
                c == '`' -> appendInlineCode(source, index, out)
                c == '[' -> appendLink(source, index, out)
                c == '<' -> appendAngleLink(source, index, out)
                (c == 'h' || c == 'H') && startsWithHttp(source, index) &&
                    (index == 0 || !source[index - 1].isLetterOrDigit()) ->
                    appendBareLink(source, index, out)
                c == '*' || c == '_' -> appendEmphasis(source, index, out)
                c == '#' -> skipHashes(source, index, out)
                else -> {
                    out.append(c)
                    index + 1
                }
            }
        }
    }

    private fun appendInlineCode(source: String, start: Int, out: SpannableStringBuilder): Int {
        var ticks = 0
        while (start + ticks < source.length && source[start + ticks] == '`') ticks++
        val fence = "`".repeat(ticks)
        val close = source.indexOf(fence, start + ticks)
        if (close < 0) {
            // Drop an unmatched backtick instead of showing it as raw text.
            return start + ticks
        }

        var code = source.substring(start + ticks, close)
        if (code.length >= 2 && code.startsWith(" ") && code.endsWith(" ") && code.trim().isNotEmpty()) {
            code = code.substring(1, code.length - 1)
        }
        val spanStart = out.length
        out.append(code)
        if (out.length > spanStart) {
            out.setSpan(TypefaceSpan("monospace"), spanStart, out.length, spanFlags)
            out.setSpan(RelativeSizeSpan(0.92f), spanStart, out.length, spanFlags)
            out.setSpan(ForegroundColorSpan(codeText), spanStart, out.length, spanFlags)
            out.setSpan(BackgroundColorSpan(codeBg), spanStart, out.length, spanFlags)
        }
        return close + ticks
    }

    private fun appendLink(source: String, start: Int, out: SpannableStringBuilder): Int {
        val closeLabel = source.indexOf(']', start + 1)
        if (closeLabel < 0 || closeLabel + 1 >= source.length || source[closeLabel + 1] != '(') {
            out.append('[')
            return start + 1
        }
        val closeUrl = source.indexOf(')', closeLabel + 2)
        if (closeUrl < 0) {
            out.append('[')
            return start + 1
        }

        val label = source.substring(start + 1, closeLabel)
        val url = source.substring(closeLabel + 2, closeUrl).trim().trim('<', '>')
        val spanStart = out.length
        if (label.isNotBlank()) {
            appendInline(label, out)
        } else {
            out.append(url)
        }
        if (url.isNotEmpty() && out.length > spanStart) {
            out.setSpan(LinkSpan(url, link), spanStart, out.length, spanFlags)
        }
        return closeUrl + 1
    }

    private fun appendAngleLink(source: String, start: Int, out: SpannableStringBuilder): Int {
        val close = source.indexOf('>', start + 1)
        if (close < 0) {
            out.append('<')
            return start + 1
        }
        val inner = source.substring(start + 1, close).trim()
        if (!startsWithHttp(inner, 0)) {
            out.append('<')
            return start + 1
        }
        val spanStart = out.length
        out.append(inner)
        out.setSpan(LinkSpan(inner, link), spanStart, out.length, spanFlags)
        return close + 1
    }

    private fun appendBareLink(source: String, start: Int, out: SpannableStringBuilder): Int {
        var end = start
        while (end < source.length) {
            val c = source[end]
            if (c.isWhitespace() || c == '<' || c == '>' || c == '"') break
            end++
        }
        while (end > start && source[end - 1] in ".,;:!?)]}") end--
        if (end <= start) {
            out.append(source[start])
            return start + 1
        }

        val url = source.substring(start, end)
        val spanStart = out.length
        out.append(url)
        out.setSpan(LinkSpan(url, link), spanStart, out.length, spanFlags)
        return end
    }

    private fun appendEmphasis(source: String, start: Int, out: SpannableStringBuilder): Int {
        val first = source[start]

        // ***bold italic*** and ___bold italic___
        if (start + 2 < source.length &&
            ((first == '*' && source.startsWith("***", start)) ||
                (first == '_' && source.startsWith("___", start)))
        ) {
            val delimiter = first.toString().repeat(3)
            val close = source.indexOf(delimiter, start + 3)
            if (close > start + 3) {
                val spanStart = out.length
                appendInline(source.substring(start + 3, close), out)
                if (out.length > spanStart) {
                    out.setSpan(StyleSpan(Typeface.BOLD), spanStart, out.length, spanFlags)
                    out.setSpan(StyleSpan(Typeface.ITALIC), spanStart, out.length, spanFlags)
                }
                return close + 3
            }
            return start + 3
        }

        // **bold** and __bold__
        if (start + 1 < source.length &&
            ((first == '*' && source[start + 1] == '*') ||
                (first == '_' && source[start + 1] == '_'))
        ) {
            val delimiter = if (first == '*') "**" else "__"
            val close = source.indexOf(delimiter, start + 2)
            if (close > start + 2) {
                val spanStart = out.length
                appendInline(source.substring(start + 2, close), out)
                if (out.length > spanStart) {
                    out.setSpan(StyleSpan(Typeface.BOLD), spanStart, out.length, spanFlags)
                }
                return close + 2
            }
            // Drop unmatched bold markers.
            return start + 2
        }

        if (first == '*') {
            val close = findSingleClose(source, '*', start + 1)
            if (close > start + 1) {
                val spanStart = out.length
                appendInline(source.substring(start + 1, close), out)
                if (out.length > spanStart) {
                    out.setSpan(StyleSpan(Typeface.ITALIC), spanStart, out.length, spanFlags)
                }
                return close + 1
            }
            // Drop a stray asterisk.
            return start + 1
        }

        // Keep a single underscore, as in file_name or snake_case.
        out.append(first)
        return start + 1
    }

    private fun findSingleClose(source: String, char: Char, from: Int): Int {
        var index = from
        while (index < source.length) {
            if (source[index] == char) {
                if (index + 1 < source.length && source[index + 1] == char) {
                    index += 2
                    continue
                }
                return index
            }
            index++
        }
        return -1
    }

    private fun skipHashes(source: String, start: Int, out: SpannableStringBuilder): Int {
        var end = start
        while (end < source.length && source[end] == '#') end++
        val count = end - start
        val beforeSpace = start == 0 || source[start - 1].isWhitespace()
        val afterSpace = end >= source.length || source[end].isWhitespace()

        if (count >= 2 || (beforeSpace && afterSpace)) {
            // Remove stray heading markers and one space after them.
            return if (end < source.length && source[end] == ' ') end + 1 else end
        }

        out.append(source, start, end)
        return end
    }

    private fun startsWithHttp(source: String, index: Int): Boolean =
        source.startsWith("http://", index, ignoreCase = true) ||
            source.startsWith("https://", index, ignoreCase = true)

    private class LinkSpan(url: String, private val color: Int) : URLSpan(url) {
        override fun updateDrawState(ds: TextPaint) {
            super.updateDrawState(ds)
            ds.color = color
            ds.isUnderlineText = true
        }
    }
}
