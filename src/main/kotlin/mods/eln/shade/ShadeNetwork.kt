package mods.eln.shade

import cpw.mods.fml.common.FMLCommonHandler
import cpw.mods.fml.common.eventhandler.SubscribeEvent
import cpw.mods.fml.common.gameevent.TickEvent
import cpw.mods.fml.common.network.NetworkRegistry
import cpw.mods.fml.common.network.ByteBufUtils
import cpw.mods.fml.common.network.simpleimpl.IMessage
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler
import cpw.mods.fml.common.network.simpleimpl.MessageContext
import cpw.mods.fml.relauncher.Side
import io.netty.buffer.ByteBuf
import mods.eln.misc.Coordinate
import net.minecraft.entity.player.EntityPlayerMP
import java.util.concurrent.ConcurrentHashMap

class ShadePress(var x: Int = 0, var y: Int = 0, var z: Int = 0,
                 var button: Int = 0, var held: Boolean = false) : IMessage {
    override fun toBytes(buf: ByteBuf) {
        buf.writeInt(x).writeInt(y).writeInt(z).writeByte(button).writeBoolean(held)
    }
    override fun fromBytes(buf: ByteBuf) {
        x = buf.readInt()
        y = buf.readInt()
        z = buf.readInt()
        button = buf.readByte().toInt()
        held = buf.readBoolean()
    }
}

class ShadeConfig(var window: Int = 0, var channel: String = "", var supply: String = "",
                  var length: Int = 0, var pitch: Int = 0, var fabric: Int = -2) : IMessage {
    override fun toBytes(buf: ByteBuf) {
        buf.writeInt(window)
        ByteBufUtils.writeUTF8String(buf, channel)
        ByteBufUtils.writeUTF8String(buf, supply)
        buf.writeByte(length).writeByte(pitch).writeByte(fabric)
    }
    override fun fromBytes(buf: ByteBuf) {
        window = buf.readInt()
        channel = ByteBufUtils.readUTF8String(buf)
        supply = ByteBufUtils.readUTF8String(buf)
        length = buf.readByte().toInt()
        pitch = buf.readByte().toInt()
        fabric = buf.readByte().toInt()
    }
}

internal fun channelName(name: String): String = name.trim().take(64).takeUnless { it.all(Char::isDigit) }.orEmpty()

// A position command alone cannot turn the slats when the blind is already at its limit.
internal fun heldShadeCommand(up: Boolean, send: (tilt: Boolean, value: Double) -> Unit) {
    send(false, if (up) 0.0 else 100.0)
    send(true, if (up) -SLAT_LIMIT else SLAT_LIMIT)
}

object ShadeNetwork : IMessageHandler<ShadePress, IMessage> {
    val net = NetworkRegistry.INSTANCE.newSimpleChannel("eln.shade")
    private val pending = ConcurrentHashMap<EntityPlayerMP, ShadePress>()
    private val configs = ConcurrentHashMap<EntityPlayerMP, ShadeConfig>()

    fun register() {
        net.registerMessage(this, ShadePress::class.java, 0, Side.SERVER)
        net.registerMessage(IMessageHandler<ShadeConfig, IMessage> { msg, ctx ->
            configs[ctx.serverHandler.playerEntity] = msg
            null
        }, ShadeConfig::class.java, 1, Side.SERVER)
        FMLCommonHandler.instance().bus().register(this)
    }

    override fun onMessage(msg: ShadePress, ctx: MessageContext): IMessage? {
        pending[ctx.serverHandler.playerEntity] = msg
        return null
    }

    // Closing immediately after Apply can precede the next server tick.
    internal fun applyPending(player: EntityPlayerMP, menu: ShadeContainer?) {
        val msg = configs.remove(player) ?: return
        if (menu == null || menu.windowId != msg.window || !menu.canInteractWith(player)) return
        val settings = if (!menu.panel && menu.tile.kind == AWNING) {
            val old = menu.tile.awning
            val color = when (msg.fabric) {
                -2 -> old.color
                -1 -> -1
                else -> {
                    val inv = player.inventory
                    if (fabricColor(inv.itemStack) != msg.fabric &&
                        inv.mainInventory.none { fabricColor(it) == msg.fabric }) return
                    msg.fabric
                }
            }
            AwningSettings(msg.length, msg.pitch, color).takeIf { it.valid() } ?: return
        } else null
        for (part in menu.tile.row()) {
            part.channel = channelName(msg.channel)
            if (!menu.panel) part.supply = channelName(msg.supply)
            if (settings != null) part.configureAwning(settings)
            part.changed()
        }
    }

    @SubscribeEvent fun tick(event: TickEvent.ServerTickEvent) {
        if (event.phase != TickEvent.Phase.END) return
        for (player in configs.keys) applyPending(player, player.openContainer as? ShadeContainer)
        for (player in pending.keys) {
            val msg = pending.remove(player) ?: continue
            if (player.isDead || msg.button !in -1..1 ||
                player.getDistanceSq(msg.x + .5, msg.y + .5, msg.z + .5) > 36) continue
            val w = player.worldObj
            if (w.getBlock(msg.x, msg.y, msg.z) !== Shades.switch) continue
            val panel = w.getTileEntity(msg.x, msg.y, msg.z) as? ShadeTile ?: continue
            val pos = Coordinate(panel)
            val direction = msg.button
            if (direction == 0) ShadeRadio.send(pos, panel.channel, false, null)
            else if (msg.held) heldShadeCommand(direction > 0) { tilt, value ->
                ShadeRadio.send(pos, panel.channel, tilt, value)
            }
            else ShadeRadio.send(pos, panel.channel, true, direction * 5.0, relative = true)
        }
    }
}
