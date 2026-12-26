package mods.eln.transparentnode.floodlight

import mods.eln.item.lampitem.LedWhite
import mods.eln.sixnode.plc.ShaderLamp
import mods.eln.misc.*
import mods.eln.misc.HybridNodeDirection.*
import mods.eln.node.transparent.*
import net.minecraft.client.gui.GuiScreen
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.item.ItemStack
import org.lwjgl.opengl.GL11
import java.io.DataInputStream
import java.io.IOException

class FloodlightRender(tileEntity: TransparentNodeEntity, transparentNodeDescriptor: TransparentNodeDescriptor) :
    TransparentNodeElementRender(tileEntity, transparentNodeDescriptor) {

    internal var level1 = 0
    internal var level2 = 0
    override val inventory = TransparentNodeElementInventory(2, 64, this)
    val descriptor = transparentNodeDescriptor as FloodlightDescriptor

    private var rotationAxis = XN
    private var blockFacing = XN
    var motorized = false
    private var powered = false
    var swivelAngle = 0.0
    var headAngle = 0.0
    var beamWidth = 0.0
    internal var white1: LedWhite? = null
    internal var white2: LedWhite? = null
    private var lamp1Stack: ItemStack? = null
    private var lamp2Stack: ItemStack? = null

    override fun networkUnserialize(stream: DataInputStream) {
        super.networkUnserialize(stream)
        try {
            rotationAxis = HybridNodeDirection.fromInt(stream.readInt())!!
            blockFacing = HybridNodeDirection.fromInt(stream.readInt())!!
            motorized = stream.readBoolean()
            powered = stream.readBoolean()
            swivelAngle = stream.readDouble()
            headAngle = stream.readDouble()
            beamWidth = stream.readDouble()
            level1 = stream.readUnsignedByte()
            level2 = stream.readUnsignedByte()
            white1 = LedWhite.unpack(stream.readInt())
            white2 = LedWhite.unpack(stream.readInt())
            lamp1Stack = Utils.unserialiseItemStack(stream)
            lamp2Stack = Utils.unserialiseItemStack(stream)
        } catch (e: IOException) {
            e.printStackTrace()
        }
    }

    internal fun shaderLamp(): ShaderLamp? {
        if (!powered || (white1 == null && white2 == null) || level1 + level2 == 0) return null
        val axis = FloodlightBeam.createRotationVector(swivelAngle, headAngle, rotationAxis, blockFacing)
        val a = white1?.rgb ?: 0xfff5ef
        val b = white2?.rgb ?: 0xfff5ef
        fun mix(shift: Int) = (((a shr shift and 255) * level1 + (b shr shift and 255) * level2) /
            (level1 + level2)) shl shift
        val bulbs = (if (level1 > 0) 1 else 0) + (if (level2 > 0) 1 else 0)
        return ShaderLamp(tileEntity.xCoord + .5, tileEntity.yCoord + .5, tileEntity.zCoord + .5,
            maxOf(level1, level2), "led", doubleArrayOf(axis.xCoord, axis.yCoord, axis.zCoord),
            kotlin.math.tan(Math.toRadians(beamWidth.coerceIn(0.0, 45.0) / 2)).toFloat().coerceAtLeast(.08f),
            FloodlightProcess.BASE_THROW_DISTANCE * bulbs + 2f, mix(16) or mix(8) or mix(0))
    }

    override fun draw() {
        glNormalizePlacement(rotationAxis, blockFacing)
        descriptor.draw(swivelAngle, headAngle, lamp1Stack, lamp2Stack, powered, white1?.surfaceRgb, white2?.surfaceRgb)
    }

    override fun newGuiDraw(side: Direction, player: EntityPlayer): GuiScreen {
        return FloodlightGui(player, this)
    }

    private fun glNormalizePlacement(axis: HybridNodeDirection, facing: HybridNodeDirection) {
        when (axis) {
            XN -> {
                GL11.glRotated(-90.0, 0.0, 0.0, 1.0)
                GL11.glRotated(180.0, -1.0, 0.0, 0.0)

                when (facing) {
                    XN -> TODO("Unused - impossible rotation direction. If you get this message there's a bug in the code.")
                    XP -> TODO("Unused - impossible rotation direction. If you get this message there's a bug in the code.")
                    YN -> GL11.glRotated(0.0, 0.0, 1.0, 0.0)
                    YP -> GL11.glRotated(180.0, 0.0, 1.0, 0.0)
                    ZN -> GL11.glRotated(-90.0, 0.0, 1.0, 0.0)
                    ZP -> GL11.glRotated(90.0, 0.0, 1.0, 0.0)
                }
            }
            XP -> {
                GL11.glRotated(-90.0, 0.0, 0.0, 1.0)
                GL11.glRotated(0.0, -1.0, 0.0, 0.0)

                when (facing) {
                    XN -> TODO("Unused - impossible rotation direction. If you get this message there's a bug in the code.")
                    XP -> TODO("Unused - impossible rotation direction. If you get this message there's a bug in the code.")
                    YN -> GL11.glRotated(0.0, 0.0, 1.0, 0.0)
                    YP -> GL11.glRotated(180.0, 0.0, 1.0, 0.0)
                    ZN -> GL11.glRotated(90.0, 0.0, 1.0, 0.0)
                    ZP -> GL11.glRotated(-90.0, 0.0, 1.0, 0.0)
                }
            }
            YN -> {
                when (facing) {
                    XN -> {
                        GL11.glRotated(180.0, -1.0, 0.0, 0.0)
                        GL11.glRotated(180.0, 0.0, 1.0, 0.0)
                    }
                    XP -> {
                        GL11.glRotated(180.0, 1.0, 0.0, 0.0)
                        GL11.glRotated(0.0, 0.0, 1.0, 0.0)
                    }
                    YN -> TODO("Unused - impossible rotation direction. If you get this message there's a bug in the code.")
                    YP -> TODO("Unused - impossible rotation direction. If you get this message there's a bug in the code.")
                    ZN -> {
                        GL11.glRotated(180.0, 0.0, 0.0, -1.0)
                        GL11.glRotated(90.0, 0.0, 1.0, 0.0)
                    }
                    ZP -> {
                        GL11.glRotated(180.0, 0.0, 0.0, 1.0)
                        GL11.glRotated(-90.0, 0.0, 1.0, 0.0)
                    }
                }
            }
            YP -> {
                when (facing) {
                    XN -> {
                        GL11.glRotated(0.0, -1.0, 0.0, 0.0)
                        GL11.glRotated(180.0, 0.0, 1.0, 0.0)
                    }
                    XP -> {
                        GL11.glRotated(0.0, 1.0, 0.0, 0.0)
                        GL11.glRotated(0.0, 0.0, 1.0, 0.0)
                    }
                    YN -> TODO("Unused - impossible rotation direction. If you get this message there's a bug in the code.")
                    YP -> TODO("Unused - impossible rotation direction. If you get this message there's a bug in the code.")
                    ZN -> {
                        GL11.glRotated(0.0, 0.0, 0.0, -1.0)
                        GL11.glRotated(90.0, 0.0, 1.0, 0.0)
                    }
                    ZP -> {
                        GL11.glRotated(0.0, 0.0, 0.0, 1.0)
                        GL11.glRotated(-90.0, 0.0, 1.0, 0.0)
                    }
                }
            }
            ZN -> {
                GL11.glRotated(-90.0, 0.0, 0.0, 1.0)
                GL11.glRotated(90.0, -1.0, 0.0, 0.0)

                when (facing) {
                    XN -> GL11.glRotated(90.0, 0.0, 1.0, 0.0)
                    XP -> GL11.glRotated(-90.0, 0.0, 1.0, 0.0)
                    YN -> GL11.glRotated(0.0, 0.0, 1.0, 0.0)
                    YP -> GL11.glRotated(180.0, 0.0, 1.0, 0.0)
                    ZN -> TODO("Unused - impossible rotation direction. If you get this message there's a bug in the code.")
                    ZP -> TODO("Unused - impossible rotation direction. If you get this message there's a bug in the code.")
                }
            }
            ZP -> {
                GL11.glRotated(-90.0, 0.0, 0.0, 1.0)
                GL11.glRotated(-90.0, -1.0, 0.0, 0.0)

                when (facing) {
                    XN -> GL11.glRotated(-90.0, 0.0, 1.0, 0.0)
                    XP -> GL11.glRotated(90.0, 0.0, 1.0, 0.0)
                    YN -> GL11.glRotated(0.0, 0.0, 1.0, 0.0)
                    YP -> GL11.glRotated(180.0, 0.0, 1.0, 0.0)
                    ZN -> TODO("Unused - impossible rotation direction. If you get this message there's a bug in the code.")
                    ZP -> TODO("Unused - impossible rotation direction. If you get this message there's a bug in the code.")
                }
            }
        }
    }

}