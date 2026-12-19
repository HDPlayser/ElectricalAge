package mods.eln.transparentnode

import mods.eln.i18n.I18N.tr
import mods.eln.generic.GenericItemUsingDamageSlot
import mods.eln.gui.GuiContainerEln
import mods.eln.gui.GuiHelperContainer
import mods.eln.gui.ISlotSkin.SlotSkin
import mods.eln.item.HeatingCorpElement
import mods.eln.misc.BasicContainer
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.inventory.IInventory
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

class BoilerContainer(player: EntityPlayer, inventory: IInventory, private val boiler: SteamBoiler?) :
    BasicContainer(player, inventory, arrayOf(
        GenericItemUsingDamageSlot(inventory, 0, 10, 23, 1, HeatingCorpElement::class.java,
            SlotSkin.medium, arrayOf(tr("Heating element slot")))
    )) {
    val values = IntArray(10)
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

class BoilerGui(private val panel: BoilerContainer, private val title: String) : GuiContainerEln(panel) {
    override fun newHelper() = GuiHelperContainer(this, 208, 232, 24, 150)

    override fun postDraw(f: Float, x: Int, y: Int) {
        super.postDraw(f, x, y)
        val v = panel.values
        fun row(y: Int, label: String, value: String, left: Int = 8) {
            drawString(left, y, label)
            drawString(xSize - 8 - fontRendererObj.getStringWidth(value), y, value)
        }
        fun tank(y: Int, name: String, amount: Int, capacity: Int, color: Int) {
            row(y, name, tr("%1$ / %2$ mB", amount, capacity))
            val left = guiLeft + 8
            val top = guiTop + y + 9
            val width = xSize - 16
            drawRect(left, top, left + width, top + 4, 0xff555555.toInt())
            if (amount > 0) drawRect(left, top, left + width * amount / capacity, top + 4, color)
        }
        fun rate(tenths: Int) = tr("%1$ mB/s", String.format(Locale.getDefault(), "%.1f", tenths / 10.0))
        drawString(8, 6, title)
        if (v[8] == 0) drawString(34, 20, tr("Insert heating element"))
        else row(20, tr("Heater limit"), tr("%1$ W", v[8]), 34)
        row(32, tr("Max. electric steam"), tr("%1$ mB/s", v[9]), 34)
        row(45, tr("Electrical power"), tr("%1$ W", v[0]))
        row(56, tr("Temperature"), tr("%1$ °C", v[1]))
        tank(67, tr("Water"), v[2], 8000, 0xff387ec1.toInt())
        tank(83, tr("Steam"), v[3], 16000, 0xffe6f4ff.toInt())
        drawString(8, 99, tr("Flow rates (5 s average)"))
        row(109, tr("Water intake"), rate(v[4]))
        row(119, tr("Water consumed"), rate(v[5]))
        row(129, tr("Steam produced"), tr("%1$ mB/s", v[7]))
        row(139, tr("Steam delivered"), tr("%1$ mB/s", v[6]))
    }
}
