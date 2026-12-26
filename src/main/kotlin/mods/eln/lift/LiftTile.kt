package mods.eln.lift

import mods.eln.Eln
import mods.eln.i18n.I18N.tr
import mods.eln.misc.Coordinate
import mods.eln.misc.Direction
import mods.eln.misc.GhostPowerNode
import mods.eln.node.NodeBase
import mods.eln.node.NodeManager
import mods.eln.sim.ElectricalLoad
import mods.eln.sim.mna.component.Resistor
import net.minecraft.entity.Entity
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.nbt.NBTTagCompound
import net.minecraft.network.NetworkManager
import net.minecraft.network.play.server.S35PacketUpdateTileEntity
import net.minecraft.tileentity.TileEntity
import net.minecraft.util.*
import net.minecraft.world.EnumSkyBlock
import kotlin.math.*

class LiftTile:TileEntity() {
    var east=0
    var south=0
    var top=0
    var built=false
    var style=0
    var power=false
    val travel=Travel()
    val doors=mutableListOf<Landing>()
    val labels=mutableMapOf<Int,Label>()
    val west get()=xCoord+1
    val north get()=zCoord+1
    val roof get()=travel.level+travel.height
    val width get()=east-west
    val depth get()=south-north
    val lampX get()=east-1
    val lampZ get()=north+depth/2
    val emission get()=if(power) 15 else 8
    fun lightY()=floor(roof-0.1).toInt()
    fun contains(x:Int,y:Int,z:Int)=built && x in xCoord..east && y in yCoord..top && z in zCoord..south
    fun label(y:Int)=labels[y] ?: Label(travel.floors.indexOf(y).coerceAtLeast(0).toString().padStart(2,'0'),"")
    fun edgeX(s:Int,u:Int)=when(s){2->xCoord;3->east;else->u}
    fun edgeZ(s:Int,u:Int)=when(s){0->zCoord;1->south;else->u}
    fun doorAt(x:Int,y:Int,z:Int)=doors.firstOrNull {
        val u=if(it.side<2)x else z
        edgeX(it.side,u)==x && edgeZ(it.side,u)==z && u in it.start until it.start+it.width && y in it.y until it.y+it.height
    }
    fun open(d:Landing)=when {
        travel.manual==d.y -> 1.0
        travel.level==d.y.toDouble() -> travel.fraction
        else -> 0.0
    }
    var rescanTicks=0
    private fun updateDoors() {
        val found=scan() ?: return
        val check=Travel()
        check.configure(found,top-1)
        if(check.floors.isEmpty() || travel.level+check.height>top-1) return
        if(travel.floors.isEmpty()) {
            travel.shown=check.floors.first()
            travel.level=travel.shown.toDouble()
        }
        doors.clear()
        doors.addAll(found)
        travel.configure(doors,top-1)
        if(doors.isEmpty()) travel.height=min(3,top-yCoord-2)
        panels(true)
        sync()
    }
    private fun scan():List<Landing>? {
        val result=mutableListOf<Landing>()
        for(s in 0..3) {
            val from=if(s<2)west else north
            val end=if(s<2)east else south
            fun panel(u:Int,y:Int)=u<end && y<top && worldObj.getBlock(edgeX(s,u),y,edgeZ(s,u))===Lifts.door
            val covered=hashSetOf<Pair<Int,Int>>()
            for(y in yCoord+1 until top) for(u in from until end) {
                if(!panel(u,y) || u to y in covered) continue
                var right=u+1
                while(panel(right,y)) right++
                var up=y+1
                while(panel(u,up)) up++
                for(v in y until up) {
                    if((u>from && panel(u-1,v)) || panel(right,v)) return null
                    for(k in u until right) {
                        if(!panel(k,v) || panel(k,up)) return null
                        covered.add(k to v)
                    }
                }
                result.add(Landing(y,s,u,right-u,up-y))
            }
        }
        return result
    }
    private inline fun cells(action:(Int,Int,Int)->Unit) {
        for(x in west until east) for(z in north until south) for(y in yCoord+1 until top) action(x,y,z)
    }
    private fun panels(active:Boolean) {
        for(d in doors) for(u in d.start until d.start+d.width) for(y in d.y until d.y+d.height) {
            val x=edgeX(d.side,u)
            val z=edgeZ(d.side,u)
            if(worldObj.getBlock(x,y,z)===Lifts.door) worldObj.setBlockMetadataWithNotify(x,y,z,if(active)1 else 0,2)
        }
    }
    fun assemble(p:EntityPlayer,frame:ShaftFrame) {
        fun info(s:String) = p.addChatMessage(ChatComponentText(s))
        east=frame.east
        south=frame.south
        top=frame.top
        val found=scan() ?: return info(tr("Each lift door must form a rectangle."))
        val check=Travel()
        check.configure(found,top-1)
        if(found.isNotEmpty() && check.floors.isEmpty()) return info(tr("No usable lift landing. Leave room for the cabin and roof."))
        if(built && travel.level+check.height>top-1) return info(tr("Move the cabin down before rebuilding."))
        cells { x,y,z ->
            if(!worldObj.isAirBlock(x,y,z) && !(built && worldObj.getBlock(x,y,z)===Lifts.space))
                return info(tr("Clear the inside of the lift shaft."))
        }
        if(!built) {
            travel.shown=check.floors.firstOrNull() ?: (yCoord+1)
            travel.level=travel.shown.toDouble()
        }
        doors.clear(); doors.addAll(found)
        travel.configure(doors,top-1)
        if(doors.isEmpty()) travel.height=min(3,top-yCoord-2)
        built=true
        Lifts.track(this)
        cells { x,y,z -> if(worldObj.isAirBlock(x,y,z)) worldObj.setBlock(x,y,z,Lifts.space,0,2) }
        panels(true)
        sync()
        info(tr("Lift frame recognized."))
    }
    fun dismantle() {
        built=false
        lastLight=-1
        detach()
        panels(false)
        cells { x,y,z -> if(worldObj.getBlock(x,y,z)===Lifts.space) worldObj.setBlockToAir(x,y,z) }
        travel.speed=0.0
        travel.calls.clear()
        travel.opening=0; travel.waitTicks=0
        doors.clear()
        Lifts.forget(this)
        sync()
    }

    private val ports=mutableListOf<GhostPowerNode>()
    private val bus=ElectricalLoad()
    private val motor=Resistor(bus,null)
    private fun attach() {
        if(ports.isNotEmpty() || NodeManager.instance==null) return
        bus.serialResistance=0.001
        motor.highImpedance()
        Eln.simulator.addElectricalLoad(bus)
        Eln.simulator.addElectricalComponent(motor)
        for(dy in listOf(0,top-yCoord)) {
            val n=GhostPowerNode(Coordinate(this),Direction.XN,Coordinate(0,dy,0,0),bus,NodeBase.maskElectricalPower)
            n.initialize()
            ports.add(n)
        }
    }
    private fun detach() {
        if(ports.isEmpty()) return
        for(n in ports) if(NodeManager.instance?.getNodeFromCoordonate(n.coord)===n) n.onBreakBlock()
        ports.clear()
        Eln.simulator?.removeElectricalComponent(motor)
        Eln.simulator?.removeElectricalLoad(bus)
    }
    override fun invalidate() { Lifts.forget(this); detach(); super.invalidate() }
    override fun onChunkUnload() { Lifts.forget(this); detach(); super.onChunkUnload() }
    fun sync() { markDirty(); worldObj.markBlockForUpdate(xCoord,yCoord,zCoord) }


    fun along(s:Int,a:Double,b:Double,lo:Double,hi:Double,inside:Boolean=false):AxisAlignedBB {
        val x=if(s==2) west.toDouble() else east.toDouble()
        val z=if(s==0) north.toDouble() else south.toDouble()
        val sign=if(s==0 || s==2) -1 else 1
        val start=if(inside) -0.07 else 0.41
        val end=if(inside) 0.0 else 0.59
        val l=min(start*sign,end*sign)
        val r=max(start*sign,end*sign)
        return if(s<2) box(a,lo,z+l,b,hi,z+r) else box(x+l,lo,a,x+r,hi,b)
    }
    fun panelsAt(d:Landing,emit:(AxisAlignedBB)->Unit) {
        val a=d.start.toDouble()
        val b=a+d.width
        val y=d.y.toDouble()
        val h=min(d.height,travel.height)
        // The sill bridges the one-block gap between the cabin and the landing.
        val sx=edgeX(d.side,d.start).toDouble()
        val sz=edgeZ(d.side,d.start).toDouble()
        emit(box(sx,y-0.08,sz,sx+(if(d.side<2)d.width else 1),y+0.001,sz+(if(d.side<2)1 else d.width)))
        val span=(1-open(d))*d.width/2
        if(span>0) {
            emit(along(d.side,a,a+span,y,y+h))
            emit(along(d.side,b-span,b,y,y+h))
        }
        if(h<d.height) emit(along(d.side,a,b,y+h,y+d.height))
    }
    fun cabin(emit:(AxisAlignedBB)->Unit) {
        val x=west.toDouble(); val z=north.toDouble()
        val r=east.toDouble(); val b=south.toDouble()
        val y=travel.level
        emit(box(x,y-0.09,z,r,y+0.001,b))
        if(!travel.hatch) emit(box(x,roof,z,r,roof+0.08,b))
        else {
            if(width>1) emit(box(x+1,roof,z,r,roof+0.08,b))
            if(depth>1) emit(box(x,roof,z+1,x+1,roof+0.08,b))
        }
        for(s in 0..3) {
            var a=if(s<2)x else z
            val end=if(s<2)r else b
            val high=if(style==2)y+1.25 else roof
            for(d in doors.filter { it.side==s && open(it)>0 && it.y.toDouble()==y }.sortedBy { it.start }) {
                val gap=open(d)*d.width/2
                val mid=d.start+d.width/2.0
                if(a<mid-gap) emit(along(s,a,mid-gap,y,high,true))
                if(y+d.height<high) emit(along(s,mid-gap,mid+gap,y+d.height,high,true))
                a=mid+gap
            }
            if(a<end) emit(along(s,a,end,y,high,true))
        }
    }
    fun shapes(kind:Int,x:Int,y:Int,z:Int,ray:Boolean,emit:(AxisAlignedBB)->Unit) {
        if(kind==2) {
            val d=doorAt(x,y,z)
            if(d!=null) panelsAt(d,emit) else emit(box(x.toDouble(),y.toDouble(),z.toDouble(),x+1.0,y+1.0,z+1.0))
        } else if(y+1>=travel.level-0.1 && y<=roof+0.1) {
            cabin(emit)
            if(ray) {
                for(i in 0..15) {
                    val dx=i*0.0285
                    emit(box(east-0.55+dx,travel.level+0.45,south-0.12-dx,east-0.49+dx,travel.level+1.85,south-0.06-dx))
                }
                if(travel.hatch) emit(box(west+0.05,roof-0.15,north+0.05,west+0.18,roof+0.1,north+0.95))
            }
        }
    }
    val columns get()=ceil(sqrt(travel.floors.size/2.0)).toInt().coerceAtLeast(1)
    val rows get()=ceil(travel.floors.size.toDouble()/columns).toInt().coerceAtLeast(1)
    fun onLadder(x:Double,z:Double,y:Double)=x<west+0.65 && z<north+0.8 &&
        (travel.hatch || y>=roof || y<travel.level-0.2)
    fun keyAt(hx:Double,hy:Double,hz:Double):Int? {
        val offset=hx-hz-east+south
        if(abs(offset)>0.47 || abs(hx+hz-east-south+0.6)>0.12 || hy-travel.level !in 0.44..1.86) return null
        val col=((offset/0.905+0.5)*columns).toInt().coerceIn(0,columns-1)
        val row=((hy-travel.level-0.45)/1.4*rows).toInt().coerceIn(0,rows-1)
        return travel.floors.getOrNull(row*columns+col)
    }
    fun press(p:EntityPlayer,kind:Int,x:Int,y:Int,z:Int,hx:Double,hy:Double,hz:Double) {
        val t=travel
        if(kind==2) {
            val d=doorAt(x,y,z) ?: return
            val inside=p.posX in west.toDouble()..east.toDouble() && p.posZ in north.toDouble()..south.toDouble()
            if(inside && t.locked && t.speed==0.0 && p.isSneaking) {
                t.manual=if(t.manual==d.y) -1 else d.y
            } else if(d.y in t.floors && power && !t.locked) t.calls.add(d.y)
        } else if(kind==3) {
            if(abs(hy-roof)<0.23 && hx<west+1 && hz<north+1 && t.speed==0.0 && (!power || t.locked)) {
                t.locked=true
                t.hatch=!t.hatch
            } else if(power && !t.locked && hx>=east-0.54 && hz>=south-0.54 && hy-t.level in 0.44..1.86) {
                keyAt(hx,hy,hz)?.let { t.calls.add(it) }
            }
        }
        sync()
    }

    private fun entities(b:AxisAlignedBB)=worldObj.getEntitiesWithinAABBExcludingEntity(null,b).filterIsInstance<Entity>()
    private fun passengers()=entities(box(west.toDouble(),travel.level-0.12,north.toDouble(),east.toDouble(),roof,south.toDouble()))
        .filter { it.boundingBox.minY>=travel.level-0.15 && it.boundingBox.minY<roof && it.posX in west.toDouble()..east.toDouble() && it.posZ in north.toDouble()..south.toDouble() }
    private fun clearShaft()=entities(box(west.toDouble(),yCoord+1.0,north.toDouble(),east.toDouble(),top.toDouble(),south.toDouble()))
        .none { it is EntityPlayer && (it.boundingBox.minY<travel.level-0.15 || it.boundingBox.minY>=roof) }
    private fun blocked()=doors.any { d ->
        d.y.toDouble()==travel.level && entities(along(d.side,d.start.toDouble(),d.start+d.width.toDouble(),d.y.toDouble(),d.y+min(d.height,travel.height).toDouble()).expand(0.55,0.0,0.55))
            .any { it is net.minecraft.entity.EntityLivingBase }
    }
    fun release(p:EntityPlayer) {
        if(travel.manual>=0 && !doors.any { it.y==travel.manual && entities(along(it.side,it.start.toDouble(),it.start+it.width.toDouble(),it.y.toDouble(),it.y+it.height.toDouble())).isNotEmpty() }) travel.manual=-1
        if(clearShaft() && travel.manual<0 && !blocked()) {
            travel.hatch=false
            travel.opening=0; travel.waitTicks=0
        }
        if(travel.reset(clearShaft() && !blocked())) p.addChatMessage(ChatComponentText(tr("Lift released.")))
        else p.addChatMessage(ChatComponentText(tr("Clear the lift shaft and close all doors.")))
        sync()
    }
    private var lastLight=-1
    private var lastPower=false
    private fun refreshLight() {
        val y=lightY()
        if(y==lastLight && power==lastPower) return
        // Old saves had a source in the northwest corner. Recompute it on load as well.
        if(lastLight<0) worldObj.updateLightByType(EnumSkyBlock.Block,west,y,north)
        if(lastLight>=0 && lastLight!=y)
            worldObj.updateLightByType(EnumSkyBlock.Block,lampX,lastLight,lampZ)
        if(!worldObj.updateLightByType(EnumSkyBlock.Block,lampX,y,lampZ)) return
        lastLight=y; lastPower=power
    }
    override fun updateEntity() {
        if(!built) return
        Lifts.track(this)
        if(worldObj.isRemote) {
            refreshLight()
            return
        }
        if(!worldObj.checkChunksExist(xCoord,yCoord,zCoord,east,top,south)) {
            if(power || travel.speed!=0.0) { power=false; travel.speed=0.0; sync() }
            detach()
            return
        }
        attach()
        if(rescanTicks>0 && travel.speed==0.0 && travel.opening==0 && !travel.locked && --rescanTicks==0) updateDoors()
        val t=travel
        val old=t.level
        val prev=t.opening
        val was=power
        val speed=t.speed
        power=abs(bus.voltage)>=600
        val riders=if(t.speed!=0.0 || t.calls.isNotEmpty()) passengers() else emptyList()
        t.step(power,clearShaft(),(prev>0 || t.waitTicks>0) && blocked())
        val watts=if(t.speed!=0.0) Eln.config.getDoubleOrElse("balance.lift.runningWatts",8000.0)
            else Eln.config.getDoubleOrElse("balance.lift.standbyWatts",40.0)
        val resistance=(if(power) bus.voltage*bus.voltage else 640000.0)/watts.coerceIn(0.001,1e7)
        if(abs(motor.resistance-resistance)>resistance*0.001) motor.setResistance(resistance)
        refreshLight()
        if(old!=t.level) carry(riders,t.level-old)
        if(was!=power || old!=t.level || speed!=t.speed || prev!=t.opening) sync()
    }
    private fun carry(riders:List<Entity>,dy:Double) {
        for(e in riders) {
            if(e.ridingEntity!=null) continue
            e.setPosition(e.posX,e.posY+dy,e.posZ)
            if(e.boundingBox.minY<=travel.level+0.04 && e.motionY<=0) {
                e.onGround=true
                e.fallDistance=0f
            }
        }
    }
    override fun getRenderBoundingBox()=INFINITE_EXTENT_AABB
    override fun getMaxRenderDistanceSquared()=131072.0
    override fun getDescriptionPacket()=S35PacketUpdateTileEntity(xCoord,yCoord,zCoord,1,NBTTagCompound().also { writeToNBT(it) })
    override fun onDataPacket(net:NetworkManager,pkt:S35PacketUpdateTileEntity) {
        val old=travel.level
        val riders=if(built) passengers() else emptyList()
        readFromNBT(pkt.func_148857_g())
        if(built && abs(old-travel.level)<1.0) carry(riders,travel.level-old)
        if(built) Lifts.track(this) else Lifts.forget(this)
    }
    override fun writeToNBT(n:NBTTagCompound) {
        super.writeToNBT(n)
        n.setBoolean("built",built); n.setBoolean("power",power)
        n.setInteger("east",east); n.setInteger("south",south); n.setInteger("top",top); n.setInteger("style",style)
        val t=travel
        n.setDouble("level",t.level); n.setDouble("speed",t.speed); n.setInteger("dir",t.direction)
        n.setInteger("shown",t.shown); n.setInteger("opening",t.opening); n.setInteger("wait",t.waitTicks)
        n.setBoolean("hatch",t.hatch); n.setBoolean("locked",t.locked); n.setInteger("manual",t.manual)
        n.setIntArray("calls",t.calls.toIntArray())
        n.setIntArray("doors",doors.flatMap { listOf(it.y,it.side,it.start,it.width,it.height) }.toIntArray())
        n.setIntArray("labels",labels.keys.toIntArray())
        for((y,l) in labels) { n.setString("c$y",l.code); n.setString("n$y",l.name) }
    }
    override fun readFromNBT(n:NBTTagCompound) {
        super.readFromNBT(n)
        built=n.getBoolean("built"); power=n.getBoolean("power")
        east=n.getInteger("east"); south=n.getInteger("south"); top=n.getInteger("top"); style=n.getInteger("style")
        val t=travel
        t.level=n.getDouble("level"); t.speed=n.getDouble("speed"); t.direction=if(n.getInteger("dir")<0)-1 else 1
        t.shown=n.getInteger("shown"); t.opening=n.getInteger("opening"); t.waitTicks=n.getInteger("wait")
        t.hatch=n.getBoolean("hatch"); t.locked=n.getBoolean("locked"); t.manual=n.getInteger("manual")
        t.calls.clear(); t.calls.addAll(n.getIntArray("calls").toList())
        doors.clear()
        n.getIntArray("doors").toList().chunked(5).forEach { doors.add(Landing(it[0],it[1],it[2],it[3],it[4])) }
        t.configure(doors,top-1)
        labels.clear()
        n.getIntArray("labels").forEach { labels[it]=Label(n.getString("c$it"),n.getString("n$it")) }
    }
}
