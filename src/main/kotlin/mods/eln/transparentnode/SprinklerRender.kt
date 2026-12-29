package mods.eln.transparentnode

import mods.eln.Eln
import mods.eln.sound.LoopedSound
import mods.eln.misc.Direction
import mods.eln.misc.LRDU
import mods.eln.misc.withModelColor
import mods.eln.node.transparent.*
import net.minecraft.entity.player.EntityPlayer

import org.lwjgl.opengl.GL11.*
import java.io.DataInputStream
import kotlin.math.*

private const val brass = 0xD6A557
private const val base = 0x29343F
private const val blue = 0x148AB2
private const val steel = 0xA3B4BB

private val body = Sprayer.values().associateWith { kind ->
    machineGeometry {
        when (kind) {
            Sprayer.SUPPLY -> {
                // Local +X is the supporting wall. The inlet elbows back to the pipe centre.
                box(.474,.04,.0,.052,.8,.8,0x444F5B)
                box(.36,.04,.0,.188,.76,.76,0x939FA9)
                box(.255,.04,.0,.034,.73,.73,base)
                box(.235,.04,.0,.032,.7,.7,0xC5CED4)
                box(.214,.246,.0,.014,.052,.69,blue)
                box(.21,.045,.0,.025,.18,.41,base)
                box(.195,.045,.0,.01,.14,.37,0x0C3546)
                for (i in -3..3) box(.185,.045,i*.046,.012,.078,.024,0x63D6E6)
                box(.194,-.13,.275,.046,.128,.045,base)
                for (y in listOf(-.263,.345)) for (z in listOf(-.3,.3))
                    part(.204,y,z,.014f,.02f,steel,'x')
                for (z in listOf(-.5,.38)) {
                    box(.445,.0,z+.06,.106,.112,.12,base)
                    box(.445,.0,z+.06,.114,.05,.07,brass)
                }
                part(.36,-.44,.0,.072f,.12f,brass)
                part(.0,-.426,.0,.065f,.365f,brass,'x')
                part(.0,-.5,.0,.092f,.14f,base)
                part(.0,-.49,.0,.097f,.04f,blue)
            }
            Sprayer.POPUP -> {
                part(.0,-.5,.0,.26f,.06f,base)
                part(.0,-.44,.0,.21f,.025f,0x111921)
            }
            Sprayer.IMPACT -> {
                part(.0,-.5,.0,.29f,.07f,blue)
                part(.0,-.43,.0,.065f,.49f,steel)
                for (y in listOf(-.4,-.14,.0)) part(.0,y,.0,.1f,.055f,brass)
            }
            Sprayer.OSCILLATING -> {
                for (z in listOf(-.23,.23)) box(.0,-.46,z,.89,.075,.08,base)
                for (x in listOf(-.41,.41)) {
                    box(x,-.45,.0,.1,.09,.52,blue)
                    box(x,-.32,.0,.1,.28,.18,blue)
                }
            }
            Sprayer.CEILING -> {
                part(.0,.43,.0,.21f,.07f,steel)
                part(.0,.35,.0,.095f,.09f,brass)
                for (x in listOf(-.075,.075)) box(x,.29,.0,.025,.16,.03,brass)
                part(.0,.23,.0,.025f,.11f,0xDE3733)
                part(.0,.2,.0,.12f,.025f,brass)
            }
        }
    }
}

private val nozzle = machineGeometry {
    part(.0,-.42,.0,.095f,.32f,0x151E26,round=true)
    for (i in 0..3) part(.0,-.19 + i*.019,.0,.102f,.008f,base,round=true)
    part(.0,-.13,.0,.118f,.04f,brass,round=true)
    part(.0,-.09,.0,.09f,.025f,0x101822,round=true)
    part(.0,-.065,.0,.13f,.025f,brass,round=true)
    part(.0,-.04,.0,.104f,.014f,blue,round=true)
    part(.0,-.026,.0,.032f,.009f,steel,round=true)
}
private val hammer = machineGeometry {
    part(.0,.045,.0,.09f,.16f,brass)
    part(.0,.14,-.26,.043f,.43f,brass,'z')
}
private val lever = machineGeometry {
    box(.0,.24,.0,.045,.04,.48,steel)
    box(.0,.22,.21,.115,.11,.08,base)
}
private val bar = machineGeometry {
    part(-.41,.0,.0,.045f,.82f,steel,'x')
    for (i in -6..6) part(i*.055,.045,.0,.015f,.03f,brass)
}

internal fun drawSprinkler(kind: Sprayer, rise: Float, angle: Double, item: Boolean, stroke: Double = .0) = withModelColor {
    if (item && kind == Sprayer.SUPPLY) glTranslated(-.22,.0,.0)
    if (item && kind == Sprayer.CEILING) glTranslated(.0,-.34,.0)
    body.getValue(kind).draw()
    when (kind) {
        Sprayer.POPUP -> {
            glTranslatef(0f,-.41f*(1-rise),0f)
            glScalef(1f,.1f+.9f*rise,1f)
            nozzle.draw()
        }
        Sprayer.IMPACT -> {
            glRotated(-angle,.0,1.0,.0)
            hammer.draw()
            glRotated(stroke,.0,1.0,.0)
            lever.draw()
        }
        Sprayer.OSCILLATING -> {
            glTranslated(.0,-.26,.0)
            glRotated(angle,1.0,.0,.0)
            bar.draw()
        }
        else -> Unit
    }
}

class SprinklerRender(tile: TransparentNodeEntity, descriptor: TransparentNodeDescriptor) :
    TransparentNodeElementRender(tile, descriptor) {
    override val inventory = TransparentNodeElementInventory(0, 1, this)
    internal val kind = (descriptor as SprinklerDescriptor).kind
    internal var settings = SpraySettings()
    internal var flow = .0
    internal var demand = 0
    private var rise = 0f
    private var last = -1L
    private val mist = SprayMist()

    init {
        if (kind != Sprayer.SUPPLY) {
            addLoopedSound(object : LoopedSound("minecraft:ambient.weather.rain", coordinate()) {
                override fun getPitch() = when (kind) {
                    Sprayer.IMPACT -> 1.65f
                    Sprayer.CEILING -> 1.05f
                    else -> 1.4f
                }

                override fun getVolume(): Float {
                    if (flow <= 0 || demand <= 0) return 0f
                    return .24f * sqrt(flow / demand).toFloat().coerceIn(0f, 1f)
                }
            })
        }
    }

    override fun networkUnserialize(stream: DataInputStream) {
        super.networkUnserialize(stream)
        settings = SpraySettings.decode(stream.readUTF(),kind) ?: SpraySettings()
        flow = stream.readDouble()
        demand = stream.readInt()
        last = -1
        mist.clear()
    }

    override fun newGuiDraw(side: Direction, player: EntityPlayer) = SprayGui(this,player)
    override fun getCableRenderSide(side: Direction, lrdu: LRDU) =
        if (kind == Sprayer.SUPPLY && (lrdu == LRDU.Down || side.applyLRDU(lrdu) == front?.inverse) && (side == front?.left() || side == front?.right()))
            Eln.instance.signalCableDescriptor.render else null

    override fun refresh(deltaT: Float) {
        super.refresh(deltaT)
        rise = (rise + deltaT * if (flow > 0) 4f else -4f).coerceIn(0f,1f)
    }

    override fun cameraDrawOptimisation() = flow == .0 || kind == Sprayer.SUPPLY
    override fun unoptimizedRenderBoundingBox() = super.unoptimizedRenderBoundingBox().expand(24.0,12.0,24.0)

    override fun draw() {
        val tile = tileEntity
        val tick = tile.worldObj.totalWorldTime
        val angle = when {
            flow == .0 -> settings.start.toDouble()
            kind == Sprayer.IMPACT -> settings.bearing(tick)
            else -> (sweep(tick)-.5)*120
        }
        glPushMatrix()
        if (kind == Sprayer.SUPPLY) front?.glRotateXnRef()
        val stroke = if (flow > 0 && kind == Sprayer.IMPACT) (tick % 3)*12.0 else .0
        drawSprinkler(kind,rise,angle,false,stroke)
        glPopMatrix()
        if (flow <= 0 || kind == Sprayer.SUPPLY) return
        val x = tile.xCoord
        val y = tile.yCoord
        val z = tile.zCoord
        if (last != tick) {
            if (kind == Sprayer.IMPACT && tick % 3 == 0L && last != -1L)
                tile.worldObj.playSound(x+.5,y+.5,z+.5,"random.click",.1f,1.6f,false)
            last = tick
            mist.sample(tile,settings,kind,tick,flow/demand)
        }
        mist.draw(tile,tick,kind)
    }
}
