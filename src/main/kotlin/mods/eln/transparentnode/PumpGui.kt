package mods.eln.transparentnode

import mods.eln.gui.*
import mods.eln.i18n.I18N.tr
import mods.eln.misc.BasicContainer
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.inventory.ICrafting
import net.minecraft.inventory.IInventory

private val steps = intArrayOf(-100, -10, -1, 1, 10, 100)

class PumpContainer(player: EntityPlayer, inventory: IInventory, private val pump: SubmersiblePump?) :
    BasicContainer(player, inventory, emptyArray()) {
    val values = IntArray(5)

    override fun canInteractWith(player: EntityPlayer): Boolean {
        val unit = pump ?: return true
        val node = unit.node ?: return false
        val at = node.coordinate
        return node.element === unit && !node.isDestructing && player.worldObj === at.world() &&
            player.getDistanceSq(at.x + 0.5, at.y + 0.5, at.z + 0.5) <= 64
    }

    override fun enchantItem(player: EntityPlayer, action: Int): Boolean {
        if (pump == null || action !in steps.indices || !canInteractWith(player)) return false
        pump.adjust(steps[action])
        return true
    }

    override fun detectAndSendChanges() {
        super.detectAndSendChanges()
        val next = pump?.readings() ?: return
        for (i in next.indices) {
            if (next[i] == values[i]) continue
            values[i] = next[i]
            for (viewer in crafters) (viewer as ICrafting).sendProgressBarUpdate(this, i, next[i])
        }
    }

    override fun updateProgressBar(id: Int, value: Int) {
        if (id in values.indices) values[id] = value
    }
}

class PumpGui(private val panel: PumpContainer, private val title: String) : GuiContainerEln(panel) {
    private val controls = mutableListOf<GuiButtonEln>()
    override fun newHelper() = GuiHelperContainer(this, 208, 212, 24, 130)

    override fun initGui() {
        super.initGui()
        controls.clear()
        steps.forEachIndexed { i, step ->
            controls.add(newGuiButton(8 + i * 32, 34, 31, if (step > 0) tr("+%1$", step) else step.toString()))
        }
    }

    override fun guiObjectEvent(obj: IGuiObject) {
        val index = controls.indexOfFirst { it === obj }
        if (index >= 0) mc.playerController.sendEnchantPacket(panel.windowId, index)
    }

    override fun postDraw(f: Float, x: Int, y: Int) {
        super.postDraw(f, x, y)
        val v = panel.values
        fun row(y: Int, label: String, value: String) {
            drawString(8, y, label)
            drawString(xSize - 8 - fontRendererObj.getStringWidth(value), y, value)
        }
        drawString(8, 6, title)
        row(21, tr("Target flow"), tr("%1$ mB/t", v[0]))
        row(59, tr("Required power"), tr("%1$ W", v[0] * WATTS_PER_FLOW))
        row(71, tr("Electrical power"), tr("%1$ W", v[1]))
        row(83, tr("Pumped water"), tr("%1$ mB/t", v[2]))
        row(95, tr("Water"), tr("%1$ / %2$ mB", v[3], MAX_FLOW))
        val left = guiLeft + 8
        val top = guiTop + 105
        drawRect(left, top, left + 192, top + 4, 0xff555555.toInt())
        if (v[3] > 0) drawRect(left, top, left + 192 * v[3] / MAX_FLOW, top + 4, 0xff387ec1.toInt())
        if (v[4] == 0) drawString(8, 114, tr("No water below pump"))
    }
}
