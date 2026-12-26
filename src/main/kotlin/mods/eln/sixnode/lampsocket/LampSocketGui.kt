package mods.eln.sixnode.lampsocket

import mods.eln.item.lampitem.LedWhite
import mods.eln.gui.*
import mods.eln.i18n.I18N
import net.minecraft.entity.player.EntityPlayer

internal enum class LampSlider(val steps: IntProgression) {
    TEMPERATURE(2000..8000 step 250),
    BRIGHTNESS(0..100 step 5),
    ANGLE(LampSocketGui.MIN_ROTATION_ANGLE.toInt()..LampSocketGui.MAX_ROTATION_ANGLE.toInt());

    fun configure(bar: GuiHorizontalTrackBar) {
        bar.setRange(steps.first.toFloat(), steps.last.toFloat())
        bar.setStepIdMax((steps.last - steps.first) / steps.step)
    }

    companion object {
        const val WIDTH = 184 // 180 pixels of travel for 180 one-degree steps
    }
}

class LampSocketGui(player: EntityPlayer, val render: LampSocketRender) :
    GuiContainerEln(LampSocketContainer(player, render.inventory, render.descriptor)) {

    companion object {
        private const val ROW_HEIGHT = 26
        const val WHITE_EVENT: Byte = 4
        const val TOGGLE_GROUNDED_EVENT: Byte = 0
        const val TOGGLE_POWER_SOURCE_EVENT: Byte = 1
        const val UPDATE_LAMP_SUPPLY_CHANNEL_EVENT: Byte = 2
        const val ADJUST_ROTATION_ANGLE_EVENT: Byte = 3

        const val MIN_ROTATION_ANGLE = -90.0
        const val MAX_ROTATION_ANGLE = 90.0
    }

    private lateinit var buttonGrounded: GuiButtonEln
    private lateinit var buttonPowerSource: GuiButtonEln
    private lateinit var textboxLampSupplyChannel: GuiTextFieldEln
    private lateinit var temperature: GuiHorizontalTrackBar
    private lateinit var brightness: GuiHorizontalTrackBar
    private lateinit var angle: GuiHorizontalTrackBar
    private var hasWhite = false

    override fun newHelper(): GuiHelperContainer {
        val rows = (if (hasWhite) 2 else 0) + (if (render.descriptor.enableProjectionRotation) 1 else 0)
        val inventoryY = 62 + rows * ROW_HEIGHT
        return GuiHelperContainer(this, 212, inventoryY + 82, 26, inventoryY)
    }

    private fun slider(row: Int, setting: LampSlider) =
        newGuiHorizontalTrackBar(14, 69 + row * ROW_HEIGHT, LampSlider.WIDTH, 9).also(setting::configure)

    override fun initGui() {
        hasWhite = render.white != null
        super.initGui()
        buttonPowerSource = newGuiButton(34, 7, 144, "")
        buttonGrounded = newGuiButton(34, 33, 144, "")
        buttonGrounded.setComment(0, I18N.tr("Toggle the internal ground connection"))

        // TODO: Remove the following two lines when grounding is implemented
        buttonGrounded.setComment(1, "§4" + I18N.tr("This currently does nothing."))
        buttonGrounded.enabled = false

        textboxLampSupplyChannel = newGuiTextField(35, 37, 142)
        textboxLampSupplyChannel.setComment(0, I18N.tr("Specify the lamp supply channel"))
        textboxLampSupplyChannel.setText(render.lampSupplyChannel)

        temperature = slider(0, LampSlider.TEMPERATURE)
        brightness = slider(1, LampSlider.BRIGHTNESS)
        angle = slider(if (hasWhite) 2 else 0, LampSlider.ANGLE)
        temperature.setVisible(hasWhite)
        brightness.setVisible(hasWhite)
        angle.setVisible(render.descriptor.enableProjectionRotation)
        angle.value = render.projectionRotationAngle.toFloat()
    }

    override fun preDraw(f: Float, x: Int, y: Int) {
        super.preDraw(f, x, y)
        // Reflow the inventory when a bulb is inserted or removed while the GUI is open.
        if (hasWhite != (render.white != null)) initGui()
        render.white?.let {
            temperature.value = it.kelvin.toFloat()
            brightness.value = it.percent.toFloat()
        }

        if (render.grounded) buttonGrounded.displayString = I18N.tr("Grounded")
        else buttonGrounded.displayString = I18N.tr("Ungrounded")

        if (render.poweredByLampSupply) {
            textboxLampSupplyChannel.visible = true
            buttonGrounded.visible = false
            buttonPowerSource.displayString = I18N.tr("Powered by lamp supply")

            val lampStack = render.inventory.getStackInSlot(LampSocketContainer.LAMP_SLOT_ID)
            val cableStack = render.inventory.getStackInSlot(LampSocketContainer.CABLE_SLOT_ID)

            when {
                cableStack == null -> textboxLampSupplyChannel.setComment(1, "§4" + I18N.tr("Cable slot empty"))
                lampStack == null -> textboxLampSupplyChannel.setComment(1, "§4" + I18N.tr("Lamp slot empty"))
                render.activeLampSupplyConnection -> textboxLampSupplyChannel.setComment(1, "§2" + I18N.tr("Connected to %1$", render.lampSupplyChannel))
                else -> textboxLampSupplyChannel.setComment(1, "§4" + I18N.tr("%1$ is not in range!", render.lampSupplyChannel))
            }
        } else {
            textboxLampSupplyChannel.visible = false
            buttonGrounded.visible = true
            buttonPowerSource.displayString = I18N.tr("Powered by cable")
        }
    }

    override fun postDraw(f: Float, x: Int, y: Int) {
        super.postDraw(f, x, y)
        fun label(bar: GuiHorizontalTrackBar, title: String, value: String) {
            val top = bar.yPosition - 12
            fontRendererObj.drawString(title, bar.xPosition, top, 0x404040)
            fontRendererObj.drawString(value, bar.xPosition + bar.width - fontRendererObj.getStringWidth(value), top, 0x202020)
        }
        if (hasWhite) {
            label(temperature, I18N.tr("Color temperature"), I18N.tr("%1$ K", temperature.value.toInt()))
            label(brightness, I18N.tr("Brightness"), I18N.tr("%1$%", brightness.value.toInt()))
        }
        if (angle.visible) label(angle, I18N.tr("Beam orientation"), I18N.tr("%1$\u00B0", angle.value.toInt()))
    }

    override fun guiObjectEvent(obj: IGuiObject) {
        super.guiObjectEvent(obj)
        when (obj) {
            temperature, brightness -> {
                if (render.white == null) return
                val setting = LedWhite(temperature.value.toInt(), brightness.value.toInt())
                render.white = setting
                render.clientSetInt(WHITE_EVENT, setting.pack())
            }
            buttonGrounded -> render.clientSend(TOGGLE_GROUNDED_EVENT.toInt())
            buttonPowerSource -> render.clientSend(TOGGLE_POWER_SOURCE_EVENT.toInt())
            textboxLampSupplyChannel -> render.clientSetString(UPDATE_LAMP_SUPPLY_CHANNEL_EVENT, textboxLampSupplyChannel.text)
            angle -> render.clientSetDouble(ADJUST_ROTATION_ANGLE_EVENT, angle.value.toDouble())
        }
    }
}