package mods.eln.transparentnode

import mods.eln.i18n.I18N.tr
import net.minecraft.client.gui.inventory.GuiContainer
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.inventory.Container
import net.minecraft.inventory.ICrafting
import java.util.Locale

// Compare inventories over five seconds so intermittent 1000 mB batches remain readable.
// Inventory differences include both pushed steam and steam extracted by pipes.
internal class BoilerFlow {
    private val water = IntArray(100)
    private val steam = IntArray(100)
    private val batches = IntArray(100)
    private var cursor = 0
    private var elapsed = 0
    var waterIn = 0
        private set
    var waterUsed = 0
        private set
    var steamProduced = 0
        private set
    var steamOut = 0
        private set

    fun sample(waterLevel: Int, steamLevel: Int, boiled: Int) {
        if (elapsed > 0) {
            val oldest = if (elapsed == water.size) cursor else 0
            val used = boiled - batches[oldest]
            // Water rates use tenths of a mB/s. Steam rates use whole mB/s.
            waterIn = (waterLevel - water[oldest] + used) * 200 / elapsed
            waterUsed = used * 200 / elapsed
            steamProduced = used * STEAM_BATCH * 20 / elapsed
            steamOut = (steam[oldest] + used * STEAM_BATCH - steamLevel) * 20 / elapsed
        }
        water[cursor] = waterLevel
        steam[cursor] = steamLevel
        batches[cursor] = boiled
        cursor = (cursor + 1) % water.size
        elapsed = (elapsed + 1).coerceAtMost(water.size)
    }
}

class BoilerContainer(private val boiler: SteamBoiler?) : Container() {
    val values = IntArray(8)
    private var ticks = 0

    override fun canInteractWith(player: EntityPlayer): Boolean {
        val unit = boiler ?: return true
        val node = unit.node ?: return false
        val at = node.coordinate
        return node.element === unit && !node.isDestructing && player.worldObj === at.world() &&
            player.getDistanceSq(at.x + 0.5, at.y + 0.5, at.z + 0.5) <= 64
    }

    override fun detectAndSendChanges() {
        super.detectAndSendChanges()
        if (boiler == null || crafters.isEmpty() || ticks++ % 5 != 0) return
        val next = boiler.readings()
        for (i in next.indices) {
            if (next[i] == values[i]) continue
            values[i] = next[i]
            // Minecraft 1.7 sends signed shorts. Split large flows into two words.
            for (viewer in crafters) {
                (viewer as ICrafting).sendProgressBarUpdate(this, i * 2, next[i] and 65535)
                viewer.sendProgressBarUpdate(this, i * 2 + 1, next[i] ushr 16)
            }
        }
    }

    override fun updateProgressBar(id: Int, value: Int) {
        val i = id / 2
        if (id !in 0 until values.size * 2) return
        values[i] = if (id % 2 == 0) (values[i] and -65536) or (value and 65535)
            else (values[i] and 65535) or (value shl 16)
    }
}

class BoilerGui(private val panel: BoilerContainer, private val title: String) : GuiContainer(panel) {
    init {
        xSize = 244
        ySize = 180
    }

    override fun drawGuiContainerBackgroundLayer(partial: Float, mouseX: Int, mouseY: Int) {
        drawRect(guiLeft, guiTop, guiLeft + xSize, guiTop + ySize, 0xff879aa5.toInt())
        drawRect(guiLeft + 1, guiTop + 1, guiLeft + xSize - 1, guiTop + ySize - 1, 0xff17232d.toInt())
    }

    override fun drawGuiContainerForegroundLayer(mouseX: Int, mouseY: Int) {
        val v = panel.values
        val blue = 0x62c5ff
        val white = 0xe7f1f5
        fun row(y: Int, label: String, value: String, color: Int = white) {
            fontRendererObj.drawString(label, 12, y, 0xbbcdd8)
            fontRendererObj.drawString(value, xSize - 12 - fontRendererObj.getStringWidth(value), y, color)
        }
        fun tank(y: Int, name: String, amount: Int, capacity: Int, color: Int) {
            row(y, name, "$amount / $capacity mB", color)
            drawRect(12, y + 11, xSize - 12, y + 15, 0xff354956.toInt())
            drawRect(12, y + 11, 12 + (xSize - 24) * amount / capacity, y + 15, color or 0xff000000.toInt())
        }
        fun rate(tenths: Int) = String.format(Locale.getDefault(), "%.1f mB/s", tenths / 10.0)
        fontRendererObj.drawString(title, 12, 10, white)
        drawRect(12, 23, xSize - 12, 24, 0xff405766.toInt())
        row(30, tr("Electrical power"), "${v[0]} W", 0xffc15c)
        row(43, tr("Temperature"), "${v[1]} °C")
        tank(59, tr("Water"), v[2], 8000, blue)
        tank(80, tr("Steam"), v[3], 16000, white)
        fontRendererObj.drawString(tr("Flow rates (5 s average)"), 12, 103, 0x91abae)
        row(118, tr("Water intake"), rate(v[4]), blue)
        row(132, tr("Water consumed"), rate(v[5]), blue)
        row(146, tr("Steam produced"), "${v[7]} mB/s")
        row(160, tr("Steam delivered"), "${v[6]} mB/s")
    }
}
