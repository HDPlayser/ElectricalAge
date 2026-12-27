package mods.eln.shade

import cpw.mods.fml.relauncher.Side
import cpw.mods.fml.relauncher.SideOnly
import mods.eln.gui.*
import mods.eln.i18n.I18N.tr
import org.lwjgl.input.Keyboard

@SideOnly(Side.CLIENT)
class ShadeGui(private val menu: ShadeContainer) : GuiContainerEln(menu) {
    private var length: GuiTextFieldEln? = null
    private var pitch: GuiTextFieldEln? = null
    private val isAwning get() = !menu.panel && menu.tile.kind == AWNING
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
        showButton = null
        length = null
        pitch = null
        if (isAwning) {
            length = newGuiTextField(64, 65, 23, 2).apply {
                text = menu.tile.awning.length.toString()
                setComment(0, tr("Fabric length (1 to 16 blocks)"))
            }
            pitch = newGuiTextField(102, 65, 23, 2).apply {
                text = menu.tile.awning.pitch.toString()
                setComment(0, tr("Downward slope (0 to 45 degrees)"))
            }
        } else if (!menu.panel) showButton = newGuiButton(63, 61, 103, tr("Show collisions")).apply {
            setComment(0, tr("Highlight blocking blocks in red for 15 seconds."))
        }
    }

    override fun guiObjectEvent(obj: IGuiObject) {
        if (obj === showButton) {
            ShadeClient.highlight(menu.tile)
            mc.thePlayer.closeScreen()
            return
        }
        applySettings()
    }

    private fun applySettings(fabric: Int = -2) {
        if (listOfNotNull(radio, power).any { it.text.trim() != channelName(it.text) }) return
        val name = radio.text.trim()
        val supply = power?.text?.trim().orEmpty()
        if (isAwning) {
            val size = length?.text?.toIntOrNull() ?: return
            val degrees = pitch?.text?.toIntOrNull() ?: return
            if (!AwningSettings(size, degrees).valid()) return
            if (fabric != -2 || name != menu.tile.channel || supply != menu.tile.supply ||
                size != menu.tile.awning.length || degrees != menu.tile.awning.pitch)
                ShadeNetwork.net.sendToServer(ShadeConfig(menu.windowId, name, supply, size, degrees, fabric))
        } else if (name != menu.tile.channel || !menu.panel && supply != menu.tile.supply)
            ShadeNetwork.net.sendToServer(ShadeConfig(menu.windowId, name, supply))
    }

    override fun preDraw(f: Float, x: Int, y: Int) {
        if (isAwning != (length != null)) initGui()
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
        if (isAwning) {
            val state = menu.tile.weather
            radio.setComment(2, when {
                state.broken -> tr("Broken arms. Use a wrench on the housing to repair them.")
                state.storm > 0 -> tr("Retract now! Storm damage in %1$ seconds.", STORM_SECONDS - state.storm)
                else -> tr("Retract the awning during thunderstorms.")
            })
        }
        if (!menu.panel && !isAwning) {
            val stop = menu.tile.obstacles().firstOrNull()
            showButton?.enabled = stop != null
            radio.setComment(2, if (stop != null)
                tr("Block ID %1$ at X %2$, Y %3$, Z %4$", stop.id, stop.x, stop.y, stop.z)
            else tr("No obstacle detected"))
        }
        power?.let { status(it, menu.tile.supply, menu.powerCount) }
        applyButton.enabled = (!isAwning || (length?.text?.toIntOrNull() in 1..ROOF_REACH &&
            pitch?.text?.toIntOrNull() in 0..45)) &&
            listOfNotNull(radio, power).all { it.text.trim() == channelName(it.text) }
    }

    override fun postDraw(f: Float, x: Int, y: Int) {
        super.postDraw(f, x, y)
        drawString(10, 7, tr("Shutter channel"))
        if (!menu.panel) drawString(10, 35, tr("Power channel"))
        if (isAwning) {
            drawString(89, 67, tr("m"))
            drawString(127, 67, tr("°"))
            val left = guiLeft + 144
            val top = guiTop + 62
            drawRect(left - 1, top - 1, left + 17, top + 17, 0xff555555.toInt())
            drawRect(left, top, left + 16, top + 16, 0xffaaaaaa.toInt())
            val settings = menu.tile.awning
            if (settings.hasFabric) {
                net.minecraft.client.renderer.RenderHelper.enableGUIStandardItemLighting()
                itemRender.renderItemAndEffectIntoGUI(fontRendererObj, mc.textureManager,
                    net.minecraft.item.ItemStack(net.minecraft.init.Blocks.wool, 1, settings.color), left, top)
                net.minecraft.client.renderer.RenderHelper.disableStandardItemLighting()
            }
            if (overFabric(x, y)) drawHoveringText(listOf(tr("Click with wool or carpet to copy its color."),
                tr("Right-click to clear")), x, y, fontRendererObj)
        }
    }

    private fun overFabric(x: Int, y: Int) = x - guiLeft in 143..160 && y - guiTop in 61..78

    override fun mouseClicked(x: Int, y: Int, button: Int) {
        if (isAwning && overFabric(x, y)) {
            if (button == 1) applySettings(-1)
            else fabricColor(mc.thePlayer.inventory.itemStack)?.let { applySettings(it) }
            return
        }
        super.mouseClicked(x, y, button)
    }

    override fun onGuiClosed() {
        Keyboard.enableRepeatEvents(false)
        super.onGuiClosed()
    }
}
