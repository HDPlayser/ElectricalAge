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
import net.minecraft.util.MathHelper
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
                    color: Int, angle: Double = 0.0, yaw: Double = 0.0) {
        val cy = if (yaw == 0.0) 1.0 else cos(yaw)
        val sy = if (yaw == 0.0) 0.0 else sin(yaw)
        val c = if (angle == 0.0) 1.0 else MathHelper.cos(angle.toFloat()).toDouble()
        val s = if (angle == 0.0) 0.0 else MathHelper.sin(angle.toFloat()).toDouble()
        fun vertex(i: Int, u: Double, v: Double) {
            val dy = if (i and 2 == 0) -h / 2 else h / 2
            val dz = if (i and 4 == 0) -d / 2 else d / 2
            val vy = y + c * dy - s * dz
            val dx = if (i and 1 == 0) -w / 2 else w / 2
            val depth = s * dy + c * dz
            val vz = z + cy * depth - sy * dx
            val vx = x + cy * dx + sy * depth
            t.addVertexWithUV(vx, vy, vz, u, v)
        }
        fun face(a: Int, b: Int, e: Int, f: Int, light: Int, nx: Float, ny: Float, nz: Float) {
            t.setNormal((cy * nx + sy * nz).toFloat(), ny, (cy * nz - sy * nx).toFloat())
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

    private fun awning(tile: ShadeTile, sign: Int, partial: Float) {
        val drop = tile.drop
        val settings = tile.awning
        glTranslated(0.0, .84, HOUSING_BOTTOM - .5)
        glRotatef(-tile.fabricPitch.toFloat(), 1f, 0f, 0f)
        if (drop <= 0.0) return
        box(0.0, -.055, -drop, 1.0, .14, .075, 184)
        val arm = AwningArm(drop, tile.rowWidth, settings.length)
        fun support(side: Int) {
            val root = .435 * side
            if (tile.weather.broken) {
                // Both stubs stay attached to their respective mounting brackets.
                val stub = min(.58, drop * .42)
                box(root, -.09, -stub / 2, .06, .06, stub, 150)
                box(root, -.09 - stub / 2, -drop, .05, stub, .05, 186)
                box(root, -.09, -stub, .076, .076, .075, 72)
                return
            }
            val elbow = root - arm.inset * side
            for (end in 0..1) {
                val direction = if (end == 0) 1 else -1
                val y = -.064 - end * .055
                val z = -drop * end
                val yaw = side * direction * arm.yaw
                fun section(center: Double, size: Double, width: Double, shade: Int) {
                    box(root - side * arm.inset * center, y, z - direction * arm.half * center,
                        width, width, arm.span * size, shade, yaw = yaw)
                }
                if (arm.telescopic) {
                    val sleeve = arm.folded / arm.span
                    section(sleeve / 2, sleeve, .052, 170)
                    section((1 + sleeve) / 2, 1 - sleeve, .036, 205)
                } else {
                    section(.5, 1.0, .052, 170)
                }
                box(root, y, z, .08, .08, .08, 115)
            }
            box(elbow, -.09, -arm.half, .072, .13, .072, 112)
        }
        if (tile.first) support(-sign)
        if (tile.last) support(sign)
        if (!settings.hasFabric) return

        // Tile the wool icon at block scale and crop the final strip during travel.
        t.draw()
        bindTexture(net.minecraft.client.renderer.texture.TextureMap.locationBlocksTexture)
        val icon = net.minecraft.init.Blocks.wool.getIcon(1, settings.color)
        t.startDrawingQuads()
        val world = tile.worldObj
        val plane = if (tile.alongZ) tile.xCoord else tile.zCoord
        val strength = windAmplitude(world.getRainStrength(partial), world.getWeightedThunderStrength(partial))
        val slow = windPhase(world.totalWorldTime, partial, tile.yCoord, plane, .112)
        val fast = windPhase(world.totalWorldTime, partial, tile.yCoord, plane, .293)
        val light = 255 - tile.weather.wet * 40 / DRY_SECONDS
        var y = 0.0
        for (i in 0 until ceil(drop * 4).toInt()) {
            val start = i * .25
            val end = min(start + .25, drop)
            val next = fabricWave(end, drop, strength * slatGust(slow, fast, end.toFloat()))
            val slope = (next - y) / (end - start)
            val ny = (1 / sqrt(1 + slope * slope)).toFloat()
            val nz = (ny * slope).toFloat()
            val u = icon.minU.toDouble()
            val right = icon.maxU.toDouble()
            val v = icon.getInterpolatedV((start - floor(start)) * 16).toDouble()
            val bottom = icon.getInterpolatedV((end - floor(start)) * 16).toDouble()
            t.setNormal(0f, ny, nz)
            t.setColorOpaque_I(light * 0x010101)
            t.addVertexWithUV(-.5, y, -start, u, v)
            t.addVertexWithUV(.5, y, -start, right, v)
            t.addVertexWithUV(.5, next, -end, right, bottom)
            t.addVertexWithUV(-.5, next, -end, u, bottom)
            t.setNormal(0f, -ny, -nz)
            t.setColorOpaque_I((light - 37) * 0x010101)
            t.addVertexWithUV(-.5, next, -end, u, bottom)
            t.addVertexWithUV(.5, next, -end, right, bottom)
            t.addVertexWithUV(.5, y, -start, right, v)
            t.addVertexWithUV(-.5, y, -start, u, v)
            y = next
        }
    }

    private fun curtain(tile: ShadeTile, partial: Float) {
        val meta = tile.getBlockMetadata()
        if (tile.kind == AWNING) return awning(tile, if ((meta and 3) < 2) 1 else -1, partial)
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
        // All segments in a row share a clock and the coordinate perpendicular to the row.
        val world = tile.worldObj
        val plane = if (tile.alongZ) tile.xCoord else tile.zCoord
        val slats = tile.kind == 2
        val strength = if (slats) windAmplitude(world.getRainStrength(partial), world.getWeightedThunderStrength(partial)) else 0.0
        val slow = if (slats) windPhase(world.totalWorldTime, partial, tile.yCoord, plane, .112) else 0f
        val fast = if (slats) windPhase(world.totalWorldTime, partial, tile.yCoord, plane, .293) else 0f
        var y = drop - .045
        while (y > 0) {
            val size = min(pitch, y)
            if (tile.kind == 1) box(0.0, -y + size / 2, 0.0, 1.0, size * .96, .07, 183)
            else {
                val gust = strength * slatGust(slow, fast, y.toFloat())
                val rotation = Math.toRadians(windTilt(tile.angle, gust))
                box(0.0, -y + size / 2, gust * .001, 1.0, .018, size * .97, 209, rotation)
            }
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
            if (tile.getBlockType() === Shades.switch) buttons(tile) else if (tile.kind != 0) curtain(tile, partial)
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
