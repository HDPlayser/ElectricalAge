package mods.eln.sixnode.plc

import java.io.*

internal data class ScreenSize(val width: Int, val height: Int)

internal enum class Primitive { Text, Rect, RectFilled, Line }

internal data class Drawing(
    val type: Primitive, val x: Int, val y: Int, val endX: Int, val endY: Int,
    val color: Int, val thickness: Int, val text: String = "", val visible: Boolean = true
)

// IDs stay on the server. Client panels only receive their visible geometry.
internal data class MonitorFrame(val scale: Int, val drawings: List<Drawing>, val ids: List<String> = emptyList())

// Only the interpreter owns mutable references. The mailbox gets immutable snapshots.
internal class MonitorContext(val port: Int, val scale: Int) {
    private val objects = linkedMapOf<String, Drawing>()
    fun add(id: String, drawing: Drawing) {
        objects.remove(id)
        objects[id] = drawing
    }

    fun edit(id: String, method: String, a: Int, b: Int, c: Int, d: Int, text: String) {
        val old = objects[id] ?: return
        if (method == "Remove") {
            objects.remove(id)
            return
        }
        objects[id] = when (method) {
            "Text" -> old.copy(text = text)
            "Color" -> old.copy(color = a)
            "Visible" -> old.copy(visible = a != 0)
            "Position" -> old.copy(x = a, y = b, endX = a + old.endX - old.x, endY = b + old.endY - old.y)
            "Size" -> old.copy(endX = old.x + a, endY = old.y + b)
            "Points" -> old.copy(x = a, y = b, endX = c, endY = d)
            else -> old.copy(thickness = a.coerceAtLeast(1))
        }
    }

    fun snapshot(): MonitorFrame {
        val visible = objects.filterValues { it.visible }
        return MonitorFrame(scale, visible.values.toList(), visible.keys.toList())
    }
}

internal fun MonitorFrame.forPanel(column: Int, row: Int): MonitorFrame? {
    val left = column.toLong() * scale
    val top = row.toLong() * scale
    val local = drawings.filter {
        val x = it.x.toLong()
        val y = it.y.toLong()
        val pad = it.thickness.toLong()
        if (it.type == Primitive.Text) {
            x < left + scale && y < top + scale && x + pad * (it.text.length + 1) >= left && y + pad * 2 >= top
        } else {
            minOf(x, it.endX.toLong()) - pad < left + scale && maxOf(x, it.endX.toLong()) + pad >= left &&
                minOf(y, it.endY.toLong()) - pad < top + scale && maxOf(y, it.endY.toLong()) + pad >= top
        }
    }
    return if (local.isEmpty()) null else MonitorFrame(scale, local)
}

internal fun MonitorFrame.encode(): ByteArray {
    val bytes = ByteArrayOutputStream()
    DataOutputStream(bytes).use { out ->
        out.writeInt(scale)
        out.writeInt(drawings.size)
        for (d in drawings) {
            out.writeByte(d.type.ordinal)
            out.writeInt(d.x)
            out.writeInt(d.y)
            out.writeInt(d.endX)
            out.writeInt(d.endY)
            out.writeInt(d.color)
            out.writeInt(d.thickness)
            out.writeUTF(d.text)
        }
    }
    return bytes.toByteArray()
}

internal fun decodeFrame(bytes: ByteArray): MonitorFrame = DataInputStream(bytes.inputStream()).use { input ->
    val scale = input.readInt()
    val count = input.readInt()
    require(scale > 0 && count in 0..SOURCE_LIMIT)
    MonitorFrame(scale, List(count) {
        Drawing(Primitive.values()[input.readUnsignedByte()], input.readInt(), input.readInt(),
            input.readInt(), input.readInt(), input.readInt(), input.readInt(), input.readUTF())
    })
}
