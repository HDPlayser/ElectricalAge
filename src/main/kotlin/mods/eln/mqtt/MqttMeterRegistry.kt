package mods.eln.mqtt

import mods.eln.misc.Coordinate
import mods.eln.sixnode.mqttmeter.PlcMeterData
import net.minecraft.nbt.NBTTagCompound
import net.minecraft.nbt.NBTTagList
import java.security.SecureRandom
import java.util.Locale

/**
 * Tracks reserved MQTT meter identifiers globally so that multiple meters never reuse the same ID.
 */
object MqttMeterRegistry {
    private data class RegistryEntry(val coordinate: Coordinate, val meterId: String)

    // The world's saved MQTT table can be restored after the inverter nodes connect.
    // Keep live PLC sources separate from reservations for unloaded devices.
    private class Inverter(val at: Coordinate, val read: () -> PlcMeterData)
    private val inverters = mutableMapOf<String, Inverter>()

    @Synchronized
    internal fun clearWorld() {
        inverters.clear()
        assignments.clear()
        byId.clear()
    }

    @Synchronized
    internal fun connectInverter(at: Coordinate, requested: String, read: () -> PlcMeterData): String {
        val id = ensureMeterId(at, requested)
        inverters[id] = Inverter(Coordinate(at), read)
        return id
    }

    @Synchronized
    internal fun disconnectInverter(at: Coordinate, id: String) {
        if (inverters[id]?.at == at) inverters.remove(id)
    }

    @Synchronized
    internal fun inverterSample(id: String): PlcMeterData? = inverters[id]?.read?.invoke()

    private val assignments = mutableMapOf<String, RegistryEntry>()
    private val byId = mutableMapOf<String, Coordinate>()

    @Synchronized
    internal fun location(id: String): Coordinate? = byId[id]?.let { Coordinate(it) }
    private val random = SecureRandom()

    @JvmStatic
    @Synchronized
    fun ensureMeterId(coordinate: Coordinate?, requestedId: String?): String {
        if (coordinate == null || !coordinate.isValid) {
            return requestedId?.takeIf { it.isNotBlank() } ?: generateCandidate()
        }
        val key = keyOf(coordinate)
        val existing = assignments[key]
        if (existing != null) {
            return existing.meterId
        }

        val trimmed = requestedId?.trim()?.takeIf { it.length >= 4 }
        val candidate = when {
            trimmed != null && trimmed !in byId -> trimmed
            else -> generateUniqueId()
        }
        assignments[key] = RegistryEntry(Coordinate(coordinate), candidate)
        byId[candidate] = Coordinate(coordinate)
        return candidate
    }

    /** Replace a reservation only if its owner still holds the old ID. */
    @Synchronized
    internal fun rename(coordinate: Coordinate, old: String, replacement: String): Boolean {
        val key = keyOf(coordinate)
        if (assignments[key]?.meterId != old || replacement in byId) return false
        byId.remove(old)
        inverters.remove(old)?.let { inverters[replacement] = it }
        assignments[key] = RegistryEntry(Coordinate(coordinate), replacement)
        byId[replacement] = Coordinate(coordinate)
        return true
    }

    @JvmStatic
    @Synchronized
    fun release(coordinate: Coordinate?) {
        if (coordinate == null) return
        val key = keyOf(coordinate)
        val entry = assignments.remove(key) ?: return
        byId.remove(entry.meterId)
        disconnectInverter(coordinate, entry.meterId)
    }

    @JvmStatic
    @Synchronized
    fun readFromNbt(tag: NBTTagCompound?) {
        if (tag == null || !tag.getBoolean("present")) return
        assignments.clear()
        byId.clear()
        for ((id, inverter) in inverters) {
            assignments[keyOf(inverter.at)] = RegistryEntry(inverter.at, id)
            byId[id] = inverter.at
        }
        val list = tag.getTagList("entries", 10)
        for (i in 0 until list.tagCount()) {
            val entryTag = list.getCompoundTagAt(i)
            val coord = Coordinate()
            coord.readFromNBT(entryTag, "coord")
            val id = entryTag.getString("id")
            if (id.isNullOrEmpty()) continue
            val key = keyOf(coord)
            if (id in byId || key in assignments) continue
            assignments[key] = RegistryEntry(coord, id)
            byId[id] = coord
        }
    }

    @JvmStatic
    @Synchronized
    fun writeToNbt(tag: NBTTagCompound) {
        tag.setBoolean("present", true)
        val list = NBTTagList()
        assignments.values.forEach { entry ->
            val entryTag = NBTTagCompound()
            entry.coordinate.writeToNBT(entryTag, "coord")
            entryTag.setString("id", entry.meterId)
            list.appendTag(entryTag)
        }
        tag.setTag("entries", list)
    }

    @Synchronized
    private fun generateUniqueId(): String {
        var attempts = 0
        while (attempts < 10_000) {
            val candidate = generateCandidate()
            if (candidate !in byId) {
                return candidate
            }
            attempts++
        }
        // Fall back to timestamp-based ID if random pool is exhausted.
        val fallback = System.currentTimeMillis().toString().takeLast(6).padStart(6, '0')
        return fallback
    }

    private fun generateCandidate(): String {
        val value = random.nextInt(1_000_000)
        return String.format(Locale.US, "%06d", value)
    }

    private fun keyOf(coordinate: Coordinate): String {
        return "${coordinate.dimension}:${coordinate.x}:${coordinate.y}:${coordinate.z}"
    }
}
