package mods.eln.lift

import cpw.mods.fml.common.registry.GameRegistry
import mods.eln.Eln
import mods.eln.i18n.I18N.TR_NAME
import mods.eln.i18n.I18N.Type
import mods.eln.i18n.I18N.tr
import mods.eln.misc.Utils
import net.minecraft.block.Block
import net.minecraft.block.material.Material
import net.minecraft.entity.Entity
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Blocks
import net.minecraft.init.Items
import net.minecraft.item.ItemStack
import net.minecraft.util.*
import net.minecraft.world.*
import kotlin.math.*

object Lifts {
    val base = LiftPart(0)
    val rail = LiftPart(1)
    val door = LiftPart(2)
    val space = LiftPart(3)
    @JvmStatic fun register(client:Boolean) {
        base.setBlockName(TR_NAME(Type.TILE, "Lift controller"))
        rail.setBlockName(TR_NAME(Type.TILE, "Lift frame"))
        door.setBlockName(TR_NAME(Type.TILE, "Lift sliding door"))
        space.setBlockName(TR_NAME(Type.TILE, "Lift shaft"))
        // Keep the old registry entry for existing saves only.
        GameRegistry.registerBlock(base,"Eln.liftBase")
        GameRegistry.registerBlock(rail.setCreativeTab(Eln.creativeTabPowerDistribution),"Eln.liftFrame")
        GameRegistry.registerBlock(door.setCreativeTab(Eln.creativeTabPowerDistribution),"Eln.liftDoor")
        GameRegistry.registerBlock(space,null,"Eln.liftSpace")
        GameRegistry.registerTileEntity(LiftTile::class.java,"eln.lift")
        GameRegistry.addRecipe(ItemStack(rail,8),"III","I I","III",'I',Items.iron_ingot)
        GameRegistry.addRecipe(ItemStack(door,4),"IGI","RPR",'I',Items.iron_ingot,'G',Blocks.glass,'R',Items.redstone,'P',Blocks.piston)
        LiftNet.register()
        if(client) LiftView.register()
    }

    fun isFrame(block:Block)=block===rail || block===base

    private fun locate(w:World,x:Int,y:Int,z:Int):ShaftFrame? =
        ShaftFrame.find(x,y,z) { i,h,k -> w.blockExists(i,h,k) && isFrame(w.getBlock(i,h,k)) }

    fun activate(w:World,x:Int,y:Int,z:Int,p:EntityPlayer) {
        val frame=locate(w,x,y,z)
        if(frame==null) {
            p.addChatMessage(ChatComponentText(tr("Complete both lift frame rings and all four corner posts.")))
            return
        }
        val (i,h,k)=frame
        if(!p.canPlayerEdit(i,h,k,1,p.heldItem)) return
        if(w.getBlock(i,h,k)===rail && w.getBlockMetadata(i,h,k)!=1)
            w.setBlockMetadataWithNotify(i,h,k,1,3)
        val t=w.getTileEntity(i,h,k) as? LiftTile ?: return
        if(!t.built) t.assemble(p,frame)
    }

    private val active = java.util.concurrent.CopyOnWriteArraySet<LiftTile>()
    fun track(t:LiftTile) { active.add(t) }
    fun forget(t:LiftTile) { active.remove(t) }
    fun nearby(w:World)=active.filter { it.worldObj===w && it.built && !it.isInvalid }
    fun find(w:IBlockAccess,x:Int,y:Int,z:Int) = active.firstOrNull {
        it.worldObj === w && !it.isInvalid && it.contains(x,y,z)
    }
}

fun box(x:Double,y:Double,z:Double,u:Double,v:Double,w:Double):AxisAlignedBB =
    AxisAlignedBB.getBoundingBox(x,y,z,u,v,w)

class LiftPart(val kind:Int):Block(if(kind==3) Material.circuits else Material.iron) {
    init {
        setHardness(if(kind==3) -1f else 2f)
        setBlockTextureName(listOf("redstone_lamp_off","iron_block","iron_bars","glass")[kind])
        setLightOpacity(0)
    }
    override fun hasTileEntity(meta:Int) = kind==0 || (kind==1 && meta==1)
    override fun createTileEntity(w:World,meta:Int) = if(hasTileEntity(meta)) LiftTile() else null
    override fun isOpaqueCube() = false
    override fun renderAsNormalBlock() = false
    override fun getRenderType() = if(kind==3) -1 else 0
    override fun setBlockBoundsBasedOnState(w:IBlockAccess,x:Int,y:Int,z:Int) {
        if(kind>1) return
        fun beam(dx:Int,dy:Int,dz:Int)=Lifts.isFrame(w.getBlock(x+dx,y+dy,z+dz))
        setBlockBounds(if(beam(-1,0,0)) 0f else .38f,if(beam(0,-1,0)) 0f else .38f,
            if(beam(0,0,-1)) 0f else .38f,if(beam(1,0,0)) 1f else .62f,
            if(beam(0,1,0)) 1f else .62f,if(beam(0,0,1)) 1f else .62f)
    }
    override fun setBlockBoundsForItemRender() {
        if(kind<=1) setBlockBounds(.35f,0f,.35f,.65f,1f,.65f)
    }
    // WorldRenderer forces all faces for the camera cell, bypassing shouldSideBeRendered.
    // Keep the construction icon in the inventory and let LiftView draw assembled doors.
    private var hiddenDoorIcon:IIcon?=null

    @cpw.mods.fml.relauncher.SideOnly(cpw.mods.fml.relauncher.Side.CLIENT)
    override fun registerBlockIcons(reg:net.minecraft.client.renderer.texture.IIconRegister) {
        super.registerBlockIcons(reg)
        if(kind==2) hiddenDoorIcon=reg.registerIcon("eln:lift_door_empty")
    }

    @cpw.mods.fml.relauncher.SideOnly(cpw.mods.fml.relauncher.Side.CLIENT)
    override fun getIcon(w:IBlockAccess,x:Int,y:Int,z:Int,side:Int):IIcon {
        if(kind==2 && w.getBlockMetadata(x,y,z)==1) hiddenDoorIcon?.let { return it }
        return super.getIcon(w,x,y,z,side)
    }

    override fun shouldSideBeRendered(w:IBlockAccess,x:Int,y:Int,z:Int,s:Int):Boolean {
        if(kind==2 && w.getBlockMetadata(x-Facing.offsetsXForSide[s],y-Facing.offsetsYForSide[s],z-Facing.offsetsZForSide[s])==1) return false
        return super.shouldSideBeRendered(w,x,y,z,s)
    }
    override fun isSideSolid(w:IBlockAccess,x:Int,y:Int,z:Int,side:net.minecraftforge.common.util.ForgeDirection):Boolean =
        kind<=1
    override fun getMobilityFlag() = 2
    override fun quantityDropped(r:java.util.Random) = if(kind==3) 0 else 1
    override fun isLadder(w:IBlockAccess,x:Int,y:Int,z:Int,e:net.minecraft.entity.EntityLivingBase):Boolean {
        if(kind!=3) return false
        val t=Lifts.find(e.worldObj,x,y,z) ?: return false
        return t.onLadder(e.posX,e.posZ,e.boundingBox.minY)
    }
    override fun getLightValue(w:IBlockAccess,x:Int,y:Int,z:Int):Int {
        if(kind!=3) return 0
        val t=Lifts.find(w,x,y,z) ?: return 0
        return if(x==t.lampX && z==t.lampZ && y==t.lightY()) t.spillLight else 0
    }
    override fun getCollisionBoundingBoxFromPool(w:World,x:Int,y:Int,z:Int):AxisAlignedBB? =
        if(kind==3) null else {
            if(kind<=1) setBlockBoundsBasedOnState(w,x,y,z)
            super.getCollisionBoundingBoxFromPool(w,x,y,z)
        }

    @Suppress("UNCHECKED_CAST")
    override fun addCollisionBoxesToList(w:World,x:Int,y:Int,z:Int,mask:AxisAlignedBB,list:MutableList<*>,e:Entity?) {
        val t=if(kind>=2) Lifts.find(w,x,y,z) else null
        if(t==null) { super.addCollisionBoxesToList(w,x,y,z,mask,list,e); return }
        if(kind==3 && (y+1< t.travel.level-0.1 || y>t.roof+0.1 ||
            mask.maxY<t.travel.level-0.1 || mask.minY>t.roof+0.1)) return
        // The sill and the floor end exactly at the cell boundary. Include that face
        // even at the bottom of the shaft where no lift cell exists underneath.
        val cell=box(x.toDouble(),y-0.00001,z.toDouble(),x+1.0,y+1.0,z+1.0)
        t.shapes(kind,x,y,z,false) { b ->
            if(b.intersectsWith(mask) && b.intersectsWith(cell)) {
                // During ascent a late player packet can still describe the previous
                // floor. Let the moving platform lift those feet out of the floor.
                val feet=e?.boundingBox?.minY
                val lifting=kind==3 && b.maxY==t.travel.level && t.travel.speed>0 &&
                    feet!=null && feet<b.maxY && feet>=b.maxY-Ride.contact
                if(!lifting) (list as MutableList<AxisAlignedBB>).add(b)
            }
        }
    }

    override fun collisionRayTrace(w:World,x:Int,y:Int,z:Int,a:Vec3,b:Vec3):MovingObjectPosition? {
        if(kind<=1) {
            val frame=Lifts.find(w,x,y,z)
            if(frame!=null && (x==frame.xCoord || x==frame.east) && (z==frame.zCoord || z==frame.south)) {
                val hit=box(x+.08,y.toDouble(),z+.08,x+.92,y+1.0,z+.92).calculateIntercept(a,b)
                if(hit!=null) return MovingObjectPosition(x,y,z,hit.sideHit,hit.hitVec)
            }
        }
        if(kind<=1) {
            val tile=w.getTileEntity(x,y,z) as? LiftTile
            if(tile!=null && tile.decor.faces.isNotEmpty()) {
                val hit=box(x.toDouble(),y.toDouble(),z.toDouble(),x+1.0,y+1.0,z+1.0).calculateIntercept(a,b)
                if(hit!=null && hit.sideHit in tile.decor.faces) return MovingObjectPosition(x,y,z,hit.sideHit,hit.hitVec)
            }
        }
        if(kind!=3) return super.collisionRayTrace(w,x,y,z,a,b)
        val t=Lifts.find(w,x,y,z) ?: return null
        var hit:MovingObjectPosition?=null
        t.shapes(kind,x,y,z,true) { bounds ->
            val h=bounds.calculateIntercept(a,b)
            if(h!=null && (hit==null || a.distanceTo(h.hitVec)<a.distanceTo(hit!!.hitVec))) {
                val v=h.hitVec
                if(v.xCoord in x-0.001..x+1.001 && v.yCoord in y-0.001..y+1.001 && v.zCoord in z-0.001..z+1.001)
                    hit=MovingObjectPosition(x,y,z,h.sideHit,v)
            }
        }
        return hit
    }
    private fun decorated(w:World,x:Int,y:Int,z:Int):LiftTile? {
        if(kind==1 && w.getBlockMetadata(x,y,z)!=1) w.setBlockMetadataWithNotify(x,y,z,1,3)
        return w.getTileEntity(x,y,z) as? LiftTile
    }
    override fun onBlockActivated(w:World,x:Int,y:Int,z:Int,p:EntityPlayer,side:Int,hx:Float,hy:Float,hz:Float):Boolean {
        val wrench=p.heldItem?.let { Utils.isWrench(it) }==true
        val t=Lifts.find(w,x,y,z)
        if(wrench && (kind<=1 || t!=null)) {
            if(w.isRemote) LiftView.requestPanel(w,x,y,z)
            else if(t==null) Lifts.activate(w,x,y,z,p)
            return true
        }
        if(kind<=1 && side in 0..5 && !p.isSneaking) {
            val skin=Finish.from(p.heldItem)
            val existing=w.getTileEntity(x,y,z) as? LiftTile
            val erase=p.heldItem==null && existing?.decor?.faces?.containsKey(side)==true
            if(skin!=null || erase) {
                if(!w.isRemote && p.canPlayerEdit(x,y,z,side,p.heldItem)) {
                    val tile=decorated(w,x,y,z) ?: return false
                    if(skin==null) tile.decor.faces.remove(side) else tile.decor.faces[side]=skin
                    tile.sync()
                }
                return true
            }
        }
        if(t==null) return false
        if(!w.isRemote && t.built) t.press(p,kind,x,y,z,x+hx.toDouble(),y+hy.toDouble(),z+hz.toDouble())
        return kind>=2
    }
    override fun onBlockAdded(w:World,x:Int,y:Int,z:Int) {
        super.onBlockAdded(w,x,y,z)
        if(kind<=1 && !w.isRemote) {
            val old=RemovedLiftDecor.of(w).take("$x,$y,$z")
            if(old!=null) decorated(w,x,y,z)?.let {
                it.decor.read(old)
                it.style=old.getInteger("style")
                it.sync()
            }
        }
        if(kind==2 && !w.isRemote) Lifts.find(w,x,y,z)?.rescanTicks=12
    }
    override fun removedByPlayer(w:World,p:EntityPlayer,x:Int,y:Int,z:Int,willHarvest:Boolean):Boolean {
        if(kind==3 && Lifts.find(w,x,y,z)!=null) return false
        return super.removedByPlayer(w,p,x,y,z,willHarvest)
    }
    override fun breakBlock(w:World,x:Int,y:Int,z:Int,b:Block,meta:Int) {
        if(!w.isRemote && kind!=3) {
            val own=w.getTileEntity(x,y,z) as? LiftTile
            if(kind<=1 && own!=null && (!own.decor.empty() || own.style!=0)) {
                val data=own.decor.write()
                data.setInteger("style",own.style)
                RemovedLiftDecor.of(w).remember("$x,$y,$z",data)
            }
            val t=Lifts.find(w,x,y,z) ?: own
            if(t!=null && t.built) t.dismantle()
        }
        super.breakBlock(w,x,y,z,b,meta)
    }
}
