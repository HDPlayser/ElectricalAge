package mods.eln.sixnode.plc

import java.io.DataInputStream
import java.io.DataOutputStream

internal const val LOG_LINES = 8
internal const val LOG_LENGTH = 96
internal fun plcCharacter(c: Char) = c == '\n' || c in ' '..'~' || (c in '\u00a0'..'\u00ff' && c != '§')

internal object PlcLog {
    fun write(stream: DataOutputStream, lines: List<String>) {
        stream.writeByte(lines.size)
        lines.forEach { stream.writeUTF(it) }
    }

    fun read(stream: DataInputStream): List<String> =
        List(stream.readUnsignedByte().coerceAtMost(LOG_LINES)) { stream.readUTF().take(LOG_LENGTH) }
}
