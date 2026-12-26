package mods.eln.shade

import cpw.mods.fml.client.registry.ClientRegistry
import cpw.mods.fml.common.FMLCommonHandler
import cpw.mods.fml.common.eventhandler.SubscribeEvent
import cpw.mods.fml.common.gameevent.TickEvent
import cpw.mods.fml.relauncher.Side
import cpw.mods.fml.relauncher.SideOnly
import mods.eln.misc.Coordinate
import mods.eln.misc.withModelColor
import mods.eln.sound.LoopedSound
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.RenderGlobal
import net.minecraft.util.AxisAlignedBB
import net.minecraftforge.client.event.RenderWorldLastEvent
import net.minecraftforge.common.MinecraftForge
import net.minecraft.client.renderer.Tessellator
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer
import net.minecraft.tileentity.TileEntity
import org.lwjgl.opengl.GL11.*
import kotlin.math.*

@SideOnly(Side.CLIENT)
object ShadeClient : TileEntitySpecialRenderer() {
    private const val HOLD_TICKS = 5
    private var current: ShadeTile? = null
    private var button = 0
    private var ticks = 0
    private var highlighted: ShadeTile? = null
    private var remaining = 0

    fun highlight(tile: ShadeTile) {
        highlighted = tile
        remaining = 15 * 20
    }

    @SubscribeEvent fun drawObstacles(event: RenderWorldLastEvent) {
        val tile = highlighted ?: return
        val mc = Minecraft.getMinecraft()
        if (tile.isInvalid || mc.theWorld !== tile.worldObj) return
        val camera = mc.renderViewEntity ?: return
        val partial = event.partialTicks.toDouble()
        glPushMatrix()
        glPushAttrib(GL_ENABLE_BIT or GL_LINE_BIT or GL_CURRENT_BIT or GL_DEPTH_BUFFER_BIT)
        try {
            glTranslated(
                -camera.lastTickPosX - (camera.posX - camera.lastTickPosX) * partial,
                -camera.lastTickPosY - (camera.posY - camera.lastTickPosY) * partial,
                -camera.lastTickPosZ - (camera.posZ - camera.lastTickPosZ) * partial)
            glDisable(GL_TEXTURE_2D)
            glDisable(GL_LIGHTING)
            glDisable(GL_DEPTH_TEST)
            glDepthMask(false)
            glLineWidth(2f)
            for (hit in tile.obstacles()) {
                val box = AxisAlignedBB.getBoundingBox(hit.x.toDouble(), hit.y.toDouble(), hit.z.toDouble(),
                    hit.x + 1.0, hit.y + 1.0, hit.z + 1.0)
                RenderGlobal.drawOutlinedBoundingBox(box, 0xff2020)
            }
        } finally {
            glPopAttrib()
            glPopMatrix()
        }
    }

    fun startMotor(tile: ShadeTile) {
        val mc = Minecraft.getMinecraft()
        mc.soundHandler.playSound(object : LoopedSound("eln:Motor", Coordinate(tile)) {
            override fun getVolume() = 0.35f
            override fun update() {
                active = tile.running && !tile.isInvalid && mc.theWorld === tile.worldObj
            }
        })
    }

    fun register() {
        ClientRegistry.bindTileEntitySpecialRenderer(ShadeTile::class.java, this)
        MinecraftForge.EVENT_BUS.register(this)
        FMLCommonHandler.instance().bus().register(this)
    }

    fun press(tile: ShadeTile, direction: Int) {
        if (current != null) return
        current = tile
        button = direction
        ticks = 0
        if (direction == 0) send(tile, false)
    }

    private fun send(tile: ShadeTile, held: Boolean) {
        ShadeNetwork.net.sendToServer(ShadePress(tile.xCoord, tile.yCoord, tile.zCoord, button, held))
    }

    @SubscribeEvent fun tick(event: TickEvent.ClientTickEvent) {
        if (event.phase != TickEvent.Phase.END) return
        highlighted?.let {
            if (--remaining <= 0 || it.isInvalid || it.worldObj !== Minecraft.getMinecraft().theWorld) highlighted = null
        }
        val tile = current ?: return
        val mc = Minecraft.getMinecraft()
        if (mc.theWorld !== tile.worldObj || mc.currentScreen != null || tile.isInvalid) {
            current = null
        } else if (!mc.gameSettings.keyBindUseItem.getIsKeyPressed()) {
            if (button != 0 && ticks < HOLD_TICKS) send(tile, false)
            current = null
        } else if (++ticks == HOLD_TICKS && button != 0) send(tile, true)
    }

    private val t get() = Tessellator.instance

    // All parts share a single draw call. Rotation is around each slat's long axis.
    private fun box(x: Double, y: Double, z: Double, w: Double, h: Double, d: Double,
                    color: Int, angle: Double = 0.0) {
        val c = cos(angle)
        val s = sin(angle)
        fun vertex(i: Int, u: Double, v: Double) {
            val dy = if (i and 2 == 0) -h / 2 else h / 2
            val dz = if (i and 4 == 0) -d / 2 else d / 2
            val vy = y + c * dy - s * dz
            val vz = z + s * dy + c * dz
            val vx = x + if (i and 1 == 0) -w / 2 else w / 2
            t.addVertexWithUV(vx, vy, vz, u, v)
        }
        fun face(a: Int, b: Int, e: Int, f: Int, light: Int, nx: Float, ny: Float, nz: Float) {
            t.setNormal(nx, ny, nz)
            t.setColorOpaque_I(color * 0x010101 - light * 0x010101)
            vertex(a, 0.0, 0.0)
            vertex(b, 1.0, 0.0)
            vertex(e, 1.0, 1.0)
            vertex(f, 0.0, 1.0)
        }
        val cosX = c.toFloat()
        val sinX = s.toFloat()
        face(0, 2, 3, 1, 15, 0f, sinX, -cosX)
        face(4, 5, 7, 6, 15, 0f, -sinX, cosX)
        face(0, 4, 6, 2, 26, -1f, 0f, 0f)
        face(1, 3, 7, 5, 26, 1f, 0f, 0f)
        face(2, 6, 7, 3, 0, 0f, cosX, sinX)
        face(0, 1, 5, 4, 38, 0f, -cosX, -sinX)
    }

    private fun buttons(tile: ShadeTile) {
        for (dir in -1..1) {
            val y = .5 + dir * .2
            val z = if (current === tile && button == dir) .373 else .357
            box(0.0, y, z, .36, .17, .05, 214)
            if (dir == 0) box(0.0, y, z - .026, .077, .077, .008, 72)
            else for (i in 0..3) box(0.0, y + dir * (.031 - i * .021), z - .026, .03 + i * .033, .022, .008, 72)
        }
    }

    private fun curtain(tile: ShadeTile) {
        val meta = tile.getBlockMetadata()
        if (ShadeMount.fromMeta(meta).horizontal) {
            glTranslated(0.0, .8, HOUSING_BOTTOM - .5)
            glRotatef(90f, 1f, 0f, 0f)
        } else glTranslated(0.0, HOUSING_BOTTOM, WALL_OFFSET)
        val sign = if ((meta and 3) < 2) 1 else -1
        val h = tile.height + HOUSING_BOTTOM
        if (tile.first) box(-.471 * sign, -h / 2, 0.0, .058, h, GUIDE_HALF_DEPTH * 2, 111)
        if (tile.last) box(.471 * sign, -h / 2, 0.0, .058, h, GUIDE_HALF_DEPTH * 2, 111)
        val drop = tile.drop
        if (drop <= 0) return
        val pitch = if (tile.kind == 1) .1 else .16
        val rotation = Math.toRadians(tile.angle)
        var y = drop - .045
        while (y > 0) {
            val size = min(pitch, y)
            if (tile.kind == 1) box(0.0, -y + size / 2, 0.0, 1.0, size * .96, .07, 183)
            else box(0.0, -y + size / 2, 0.0, 1.0, .018, size * .97, 209, rotation)
            y -= pitch
        }
        box(0.0, -drop + .0225, 0.0, 1.0, .045, .12, 118)
    }

    override fun renderTileEntityAt(entity: TileEntity, x: Double, y: Double, z: Double, partial: Float) {
        if (!mods.eln.client.RenderChunks.ready(entity)) return
        val tile = entity as ShadeTile
        val profile = mods.eln.ElnProfiler.client
        if (profile.advanced) mods.eln.client.AdvancedRender.beginDraw()
        val start = if (profile.active) System.nanoTime() else 0L
        withModelColor {
            glTranslated(x + .5, y, z + .5)
            glRotatef(-90f * (tile.getBlockMetadata() and 3), 0f, 1f, 0f)
            glDisable(GL_LIGHTING)
            t.startDrawingQuads()
            if (tile.getBlockType() === Shades.switch) buttons(tile) else if (tile.kind != 0) curtain(tile)
            t.draw()
        }
        if (profile.active) {
            val elapsed = System.nanoTime() - start
            val block = tile.getBlockType()
            if (profile.advanced) mods.eln.client.AdvancedRender.draw("shade", net.minecraft.block.Block.getIdFromBlock(block), elapsed)
            profile.recordDraw(block, "shade", net.minecraft.block.Block.getIdFromBlock(block),
                block.unlocalizedName, this, elapsed)
        }
    }
}
