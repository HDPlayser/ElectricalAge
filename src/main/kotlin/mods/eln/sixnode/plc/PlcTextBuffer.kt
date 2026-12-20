package mods.eln.sixnode.plc

/** Positions are offsets into the whole document, including line breaks. */
internal class PlcTextBuffer(initial: String) {
    private data class State(val text: String, val cursor: Int, val anchor: Int)
    private var state = State(initial, initial.length, initial.length)
    private val past = ArrayDeque<State>()
    private val future = ArrayDeque<State>()
    private var preferredColumn: Int? = null
    val text get() = state.text
    val cursor get() = state.cursor
    val start get() = minOf(cursor, state.anchor)
    val end get() = maxOf(cursor, state.anchor)
    val selected get() = start != end
    val selection get() = text.substring(start, end)
    val row get() = text.take(cursor).count { it == '\n' }
    val column get() = cursor - lineStart(cursor)

    fun move(target: Int, extend: Boolean = false) {
        val to = target.coerceIn(0, text.length)
        state = State(text, to, if (extend) state.anchor else to)
        preferredColumn = null
    }

    private fun lineStart(at: Int) = text.lastIndexOf('\n', at - 1) + 1
    private fun lineEnd(at: Int) = text.indexOf('\n', at).let { if (it < 0) text.length else it }

    fun home(extend: Boolean, document: Boolean) = move(if (document) 0 else lineStart(cursor), extend)
    fun end(extend: Boolean, document: Boolean) = move(if (document) text.length else lineEnd(cursor), extend)

    fun vertical(delta: Int, extend: Boolean) {
        val wanted = preferredColumn ?: column
        val lines = text.split('\n')
        val target = (row + delta).coerceIn(lines.indices)
        move(lines.take(target).sumOf { it.length + 1 } + minOf(wanted, lines[target].length), extend)
        preferredColumn = wanted
    }

    private fun isWord(c: Char) = c.isLetterOrDigit() || c == '_'

    private fun boundary(right: Boolean): Int {
        var i = cursor
        if (right) {
            if (i < text.length && !text[i].isWhitespace()) {
                val word = isWord(text[i])
                while (i < text.length && !text[i].isWhitespace() && isWord(text[i]) == word) i++
            }
            while (i < text.length && text[i].isWhitespace()) i++
        } else {
            while (i > 0 && text[i - 1].isWhitespace()) i--
            if (i > 0) {
                val word = isWord(text[i - 1])
                while (i > 0 && !text[i - 1].isWhitespace() && isWord(text[i - 1]) == word) i--
            }
        }
        return i
    }

    fun horizontal(right: Boolean, extend: Boolean, word: Boolean) {
        val to = when {
            selected && !extend && !word -> if (right) end else start
            word -> boundary(right)
            right -> cursor + 1
            else -> cursor - 1
        }
        move(to, extend)
    }

    fun selectAll() {
        move(0)
        move(text.length, true)
    }

    fun selectWord(at: Int) {
        if (text.isEmpty()) return
        var left = at.coerceIn(0, text.lastIndex)
        if (left > 0 && !isWord(text[left]) && isWord(text[left - 1])) left--
        var right = left + 1
        if (isWord(text[left])) {
            while (left > 0 && isWord(text[left - 1])) left--
            while (right < text.length && isWord(text[right])) right++
        }
        move(left)
        move(right, true)
    }

    fun commit(updated: String, caret: Int): Boolean {
        if (updated.length > SOURCE_LIMIT) return false
        if (updated != text) {
            if (past.size == 128) past.removeFirst()
            past.addLast(state)
            future.clear()
        }
        state = State(updated, caret, caret)
        preferredColumn = null
        return true
    }

    fun insert(s: String) = commit(text.replaceRange(start, end, s), start + s.length)

    fun delete(right: Boolean, word: Boolean) {
        if (selected) {
            insert("")
            return
        }
        val other = if (word) boundary(right) else (cursor + if (right) 1 else -1).coerceIn(0, text.length)
        val from = minOf(cursor, other)
        commit(text.removeRange(from, maxOf(cursor, other)), from)
    }

    fun history(redo: Boolean) {
        val source = if (redo) future else past
        if (source.isEmpty()) return
        (if (redo) past else future).addLast(state)
        state = source.removeLast()
        preferredColumn = null
    }
}
