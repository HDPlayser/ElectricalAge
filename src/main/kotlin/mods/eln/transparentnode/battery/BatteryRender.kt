package mods.eln.transparentnode.battery

import mods.eln.misc.Direction
import mods.eln.misc.LRDUMask
import mods.eln.node.transparent.TransparentNodeDescriptor
import mods.eln.node.transparent.TransparentNodeElementRender
import mods.eln.node.transparent.TransparentNodeEntity
import net.minecraft.client.gui.GuiScreen
import net.minecraft.entity.player.EntityPlayer
import java.io.DataInputStream
import java.io.IOException
import mods.eln.transparentnode.box
import mods.eln.transparentnode.withCabinetMaterial
import org.lwjgl.opengl.GL11.*

internal fun drawLiPo(fraction: Double, item: Boolean) = withCabinetMaterial {
    if (item) {
        glScalef(0.5f, 0.5f, 0.5f)
        glTranslatef(0f, -0.5f, 0f)
    }
    glScalef(1f / 32, 1f / 32, 1f / 32)
    box(0, 16, 0, 23, 62, 28, 0x283641)
    box(0, -14, 0, 25, 4, 30, 0x18232D)
    for (y in -4..36 step 10) {
        box(-1, y, 0, 24, 9, 29, 0xD6E1E5)
        box(-13, y, 0, 1, 2, 10, 0x415766)
    }
    // Keep the display above the last drawer (top 40.5) and below the lid (47).
    val displayY = 44
    box(-12, displayY, 0, 4, 5, 27, 0x142A37)
    box(0, -12, -15, 6, 5, 2, 0xDE493A)
    box(0, -12, 15, 6, 5, 2, 0x4D82BE)
    glDisable(GL_LIGHTING)
    for (i in 0..4) box(-14, displayY, -8 + i * 4, 1, 2, 3,
        if (fraction * 5 > i) 0x4ADED0 else 0x374C56)
}

class BatteryRender(tileEntity: TransparentNodeEntity, descriptor: TransparentNodeDescriptor) : TransparentNodeElementRender(tileEntity, descriptor) {
    var energy = 0f
    var life = 0f
    var descriptor: BatteryDescriptor = descriptor as BatteryDescriptor
    var plus = false
    var minus = false
    var lrdu = LRDUMask()
    var power = 0f

    override fun cameraDrawOptimisation() = !descriptor.isLiPo

    override fun draw() {
        front?.glRotateXnRef()
        if (!descriptor.isLiPo) {
            descriptor.draw(plus, minus)
            return
        }
        val fraction = if (life > 0) energy / (descriptor.electricalStdEnergy * life) else 0.0
        drawLiPo(fraction, false)
    }

    override fun networkUnserialize(stream: DataInputStream) {
        super.networkUnserialize(stream)
        try {
            power = stream.readFloat()
            energy = stream.readFloat()
            life = stream.readShort() / 1000.0f
            lrdu.deserialize(stream)
            plus = true
            minus = true
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    override fun newGuiDraw(side: Direction, player: EntityPlayer): GuiScreen {
        return BatteryGuiDraw(this)
    }
}
