package mods.eln.item.lampitem

import mods.eln.gui.GuiContainerEln
import mods.eln.gui.IGuiObject
import mods.eln.i18n.I18N.tr
import net.minecraft.client.gui.GuiScreen

internal class LedWhiteControls(gui: GuiContainerEln, x: Int, private val send: (Int) -> Unit) {
    private val temperature = gui.newGuiButton(x, 59, 36, "")
    private val brightness = gui.newGuiButton(x + 37, 59, 28, "")
    private var current: LedWhite? = null

    fun show(white: LedWhite?) {
        current = white
        temperature.visible = white != null
        brightness.visible = white != null
        if (white == null) return
        temperature.displayString = tr("%1$ K", white.kelvin)
        brightness.displayString = tr("%1$%", white.percent)
        temperature.setComment(0, tr("Color temperature: %1$ K", white.kelvin))
        brightness.setComment(0, tr("Brightness: %1$%", white.percent))
        temperature.setComment(1, tr("Click for cooler white, Shift-click for warmer white."))
        brightness.setComment(1, tr("Click to brighten, Shift-click to dim."))
    }

    fun click(obj: IGuiObject) {
        val white = current ?: return
        val step = if (GuiScreen.isShiftKeyDown()) -1 else 1
        val next = when (obj) {
            temperature -> white.copy(kelvin = 2000 + Math.floorMod(white.kelvin - 2000 + step * 250, 6250))
            brightness -> white.copy(percent = Math.floorMod(white.percent + step * 5, 105))
            else -> return
        }
        send(next.pack())
    }
}
