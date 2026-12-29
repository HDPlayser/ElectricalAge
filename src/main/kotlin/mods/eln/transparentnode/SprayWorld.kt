package mods.eln.transparentnode

import net.minecraft.entity.EntityLivingBase
import net.minecraft.init.Blocks
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.Vec3
import net.minecraft.world.World
import kotlin.math.*

// Stop each short chord at the first collision, including the raised collision shape of fences.
internal inline fun traceJet(world: World, x: Int, y: Int, z: Int, jet: Jet, rain: Boolean,
                             visit: (Vec3, Vec3, Boolean) -> Unit) {
    val steps = if (rain) 24 else max(10, ceil(hypot(jet.dx, jet.dz)*1.6).toInt())
    var a = Vec3.createVectorHelper(x+.5+jet.x, y+.5+jet.y, z+.5+jet.z)
    for (i in 1..steps) {
        val t = i.toDouble()/steps
        val h = if (rain) jet.y - 12*t else jet.height(t)
        val spread = if (rain) min(1.0, t * 3) else t
        var b = Vec3.createVectorHelper(x+.5+jet.x+jet.dx*spread, y+.5+h, z+.5+jet.z+jet.dz*spread)
        if (!world.blockExists(floor(b.xCoord).toInt(), floor(b.yCoord).toInt(), floor(b.zCoord).toInt())) return
        val area = AxisAlignedBB.getBoundingBox(a.xCoord,a.yCoord,a.zCoord,a.xCoord,a.yCoord,a.zCoord)
            .addCoord(b.xCoord-a.xCoord,b.yCoord-a.yCoord,b.zCoord-a.zCoord).expand(.001,.001,.001)
        var hit = false
        for (box in world.func_147461_a(area)) {
            val intercept = (box as AxisAlignedBB).calculateIntercept(a,b) ?: continue
            b = intercept.hitVec
            hit = true
        }
        visit(a,b,hit)
        if (hit) break
        a = b
    }
}

internal fun sprayWorld(world: World, x: Int, y: Int, z: Int, settings: SpraySettings,
                        kind: Sprayer, tick: Long, fraction: Double) {
    val rain = kind == Sprayer.CEILING
    val reach = if (rain) 6.0 else if (kind == Sprayer.OSCILLATING) 17.0 else settings.radius+1.0
    val bounds = AxisAlignedBB.getBoundingBox(x-reach,y-12.0,z-reach,x+reach+1,y+7.0,z+reach+1)
    val burning = world.getEntitiesWithinAABB(EntityLivingBase::class.java, bounds)
        .filterIsInstance<EntityLivingBase>().filter { it.isBurning }
    settings.jets(kind,tick,fraction) { jet ->
        traceJet(world,x,y,z,jet,rain) { a,b,hit ->
            for (entity in burning) {
                val box = entity.boundingBox
                if (box.isVecInside(a) || box.calculateIntercept(a,b) != null) entity.extinguish()
            }
            // Stay on the incoming side at a wall so the spray cannot cross a block boundary.
            val bx = floor(b.xCoord + (a.xCoord-b.xCoord)*.001).toInt()
            val by = floor(b.yCoord+.001).toInt()
            val bz = floor(b.zCoord + (a.zCoord-b.zCoord)*.001).toInt()
            if (world.getBlock(bx,by,bz) === Blocks.fire) world.setBlockToAir(bx,by,bz)
            if (!rain && hit && a.yCoord > b.yCoord && abs(b.yCoord - round(b.yCoord)) < 1e-6) {
                val ground = floor(b.yCoord-.001).toInt()
                if (world.getBlock(bx,ground,bz) === Blocks.farmland && world.getBlockMetadata(bx,ground,bz) < 7)
                    world.setBlockMetadataWithNotify(bx,ground,bz,7,2)
            }
        }
    }
}
