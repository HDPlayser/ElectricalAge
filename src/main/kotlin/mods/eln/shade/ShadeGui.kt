package mods.eln.shade

import cpw.mods.fml.relauncher.Side
import cpw.mods.fml.relauncher.SideOnly
import mods.eln.gui.*
import mods.eln.i18n.I18N.tr
import org.lwjgl.input.Keyboard

@SideOnly(Side.CLIENT)
class ShadeGui(private val menu: ShadeContainer) : GuiContainerEln(menu) {
    private lateinit var radio: GuiTextFieldEln
    private var power: GuiTextFieldEln? = null
    private lateinit var applyButton: GuiButtonEln
    private var showButton: GuiButtonEln? = null

    override fun newHelper(): GuiHelperContainer =
        if (menu.panel) HelperStdContainerSmall(this) else HelperStdContainer(this)

    override fun initGui() {
        super.initGui()
        Keyboard.enableRepeatEvents(true)
        val current = if (::radio.isInitialized) radio.text else menu.tile.channel
        radio = newGuiTextField(11, 18, if (menu.panel) 154 else 116, 64).apply {
            text = current
            setComment(0, tr("Shutter channel"))
        }
        if (!menu.panel) {
            val supply = power?.text ?: menu.tile.supply
            power = newGuiTextField(11, 46, 116, 64).apply {
                text = supply
                setComment(0, tr("Power channel"))
            }
        }
        applyButton = newGuiButton(10, if (menu.panel) 34 else 61, if (menu.panel) 156 else 50, tr("Apply"))
        if (!menu.panel) showButton = newGuiButton(63, 61, 103, tr("Show collisions")).apply {
            setComment(0, tr("Highlight blocking blocks in red for 15 seconds."))
        }
    }

    override fun guiObjectEvent(obj: IGuiObject) {
        if (obj === showButton) {
            ShadeClient.highlight(menu.tile)
            mc.thePlayer.closeScreen()
            return
        }
        if (listOfNotNull(radio, power).any { it.text.trim() != channelName(it.text) }) return
        val name = radio.text.trim()
        val supply = power?.text?.trim().orEmpty()
        if (name != menu.tile.channel || !menu.panel && supply != menu.tile.supply)
            ShadeNetwork.net.sendToServer(ShadeConfig(menu.windowId, name, supply))
    }

    override fun preDraw(f: Float, x: Int, y: Int) {
        super.preDraw(f, x, y)
        fun status(field: GuiTextFieldEln, saved: String, count: Int) {
            val name = field.text.trim()
            field.setComment(1, when {
                name != channelName(name) -> "§4" + tr("Enter a channel name")
                name != saved -> "§6" + tr("Not applied")
                count > 0 -> "§2" + tr("Connected to %1$", saved)
                else -> "§4" + tr("Disconnected")
            })
        }
        status(radio, menu.tile.channel, menu.radioCount)
        if (!menu.panel) {
            val stop = menu.tile.obstacles().firstOrNull()
            showButton?.enabled = stop != null
            radio.setComment(2, if (stop != null)
                tr("Block ID %1$ at X %2$, Y %3$, Z %4$", stop.id, stop.x, stop.y, stop.z)
            else tr("No obstacle detected"))
        }
        power?.let { status(it, menu.tile.supply, menu.powerCount) }
        applyButton.enabled = listOfNotNull(radio, power).all { it.text.trim() == channelName(it.text) }
    }

    override fun postDraw(f: Float, x: Int, y: Int) {
        super.postDraw(f, x, y)
        drawString(10, 7, tr("Shutter channel"))
        if (!menu.panel) drawString(10, 35, tr("Power channel"))
    }

    override fun onGuiClosed() {
        Keyboard.enableRepeatEvents(false)
        super.onGuiClosed()
    }
}
