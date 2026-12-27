package mods.eln.shade

import cpw.mods.fml.common.registry.GameRegistry
import mods.eln.Eln
import mods.eln.i18n.I18N.TR_NAME
import mods.eln.i18n.I18N.Type
import mods.eln.GuiHandler
import mods.eln.misc.Utils
import net.minecraft.block.Block
import net.minecraft.block.BlockContainer
import net.minecraft.block.material.Material
import net.minecraft.entity.EntityLivingBase
import net.minecraft.entity.item.EntityItem
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Blocks
import net.minecraft.init.Items
import net.minecraft.item.Item
import net.minecraft.item.ItemStack
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.MathHelper
import net.minecraft.world.IBlockAccess
import net.minecraft.world.World
import java.util.Random

object Shades {
    val housing = ShadeBlock(false)
    val switch = ShadeBlock(true)
    val curtain = CurtainBlock()
    // Both registered variants are transparent. Together they encode all four wall sides.
    val closedCurtain = CurtainBlock(reverse = true)
    val roof = CurtainBlock(true)
    // Chunk.getPrecipitationHeight checks the material, independently of our collision box.
    val openRoof = CurtainBlock(true, Material.circuits)
    fun isRoof(block: Block) = block === roof || block === openRoof
    fun isCurtain(block: Block) = block === curtain || block === closedCurtain
    val roller = Item().setUnlocalizedName(TR_NAME(Type.ITEM, "Roller shutter insert")).setTextureName("eln:shade_roller")
    val awning = object : Item() {
        @cpw.mods.fml.relauncher.SideOnly(cpw.mods.fml.relauncher.Side.CLIENT)
        override fun getColorFromItemStack(stack: ItemStack, pass: Int) = 0xffaa62
    }.setUnlocalizedName(TR_NAME(Type.ITEM, "Awning insert")).setTextureName("eln:shade_roller")
    val slats = Item().setUnlocalizedName(TR_NAME(Type.ITEM, "Venetian blind insert")).setTextureName("eln:shade_slats")

    @JvmStatic fun register(client: Boolean) {
        housing.setBlockName(TR_NAME(Type.TILE, "Shade housing"))
        switch.setBlockName(TR_NAME(Type.TILE, "Shade wall switch"))
        val curtainName = TR_NAME(Type.TILE, "Shade curtain")
        curtain.setBlockName(curtainName)
        closedCurtain.setBlockName(curtainName)
        val canopyName = TR_NAME(Type.TILE, "Shade canopy")
        roof.setBlockName(canopyName)
        openRoof.setBlockName(canopyName)
        GameRegistry.registerBlock(housing.setCreativeTab(Eln.creativeTabLighting), "Eln.shadeHousing")
        GameRegistry.registerBlock(switch.setCreativeTab(Eln.creativeTabLighting), "Eln.shadeSwitch")
        GameRegistry.registerBlock(curtain, "Eln.shadeCurtain")
        GameRegistry.registerBlock(roof, null, "Eln.shadeCanopy")
        GameRegistry.registerBlock(openRoof, null, "Eln.openShadeCanopy")
        GameRegistry.registerBlock(closedCurtain, null, "Eln.closedShadeCurtain")
        GameRegistry.registerItem(roller.setCreativeTab(Eln.creativeTabLighting), "Eln.shadeRoller")
        GameRegistry.registerItem(slats.setCreativeTab(Eln.creativeTabLighting), "Eln.shadeSlats")
        GameRegistry.registerItem(awning.setCreativeTab(Eln.creativeTabLighting), "Eln.shadeAwning")
        GameRegistry.registerTileEntity(ShadeTile::class.java, "eln.shade")
        GameRegistry.addRecipe(ItemStack(housing), "III", "RPI", 'I', Items.iron_ingot, 'R', Items.redstone, 'P', Blocks.piston)
        GameRegistry.addRecipe(ItemStack(switch), " B ", "IRI", " B ", 'B', Blocks.stone_button, 'I', Items.iron_ingot, 'R', Items.redstone)
        GameRegistry.addRecipe(ItemStack(roller), "III", "SSS", 'I', Items.iron_ingot, 'S', Items.string)
        GameRegistry.addRecipe(ItemStack(awning), "III", "S S", "I I", 'I', Items.iron_ingot, 'S', Items.string)
        GameRegistry.addRecipe(ItemStack(slats), "SIS", "SIS", "SIS", 'I', Items.iron_ingot, 'S', Items.string)
        ShadeNetwork.register()
        if (client) ShadeClient.register()
    }
}

class ShadeBlock(private val panel: Boolean) : BlockContainer(Material.iron) {
    init {
        setHardness(1.5f)
        setLightOpacity(0)
        setBlockTextureName(if (panel) "quartz_block_side" else "iron_block")
    }

    override fun createNewTileEntity(world: World, meta: Int) = ShadeTile()
    override fun isOpaqueCube() = false
    override fun renderAsNormalBlock() = false
    override fun getRenderType() = 0

    override fun onBlockPlaced(w: World, x: Int, y: Int, z: Int, face: Int, hx: Float, hy: Float, hz: Float, meta: Int): Int {
        if (panel) return 0
        // Temporary placement flag. Only top/bottom placements need the player's yaw.
        if (face == 0 || face == 1) return 8
        val placement = ShadeMount.placement(face)
        val mount = ShadeMount.fromMeta(placement)
        if (mount.horizontal && w.getBlock(x - mount.dx, y, z - mount.dz) === this) {
            val adjacent = w.getBlockMetadata(x - mount.dx, y, z - mount.dz)
            // Extend a row by clicking the end of its housing.
            if ((adjacent and 1) != (placement and 1)) return adjacent
        }
        return placement
    }

    override fun onBlockPlacedBy(w: World, x: Int, y: Int, z: Int, player: EntityLivingBase, stack: ItemStack) {
        if (panel || w.getBlockMetadata(x, y, z) == 8) {
            val dir = MathHelper.floor_double(player.rotationYaw * 4.0 / 360.0 + 0.5) and 3
            w.setBlockMetadataWithNotify(x, y, z, dir, 3)
        }
        if (!panel && !w.isRemote && player is EntityPlayer) {
            val tile = w.getTileEntity(x, y, z) as? ShadeTile ?: return
            ShadePlacement.restore(player, tile)
        }
    }

    override fun setBlockBoundsBasedOnState(w: IBlockAccess, x: Int, y: Int, z: Int) {
        val dir = w.getBlockMetadata(x, y, z)
        if (!panel) {
            when (dir and 3) {
                0 -> setBlockBounds(0f, .6f, .6f, 1f, 1f, 1f)
                1 -> setBlockBounds(0f, .6f, 0f, .4f, 1f, 1f)
                2 -> setBlockBounds(0f, .6f, 0f, 1f, 1f, .4f)
                3 -> setBlockBounds(.6f, .6f, 0f, 1f, 1f, 1f)
            }
        } else when (dir) {
            0 -> setBlockBounds(.29f, .2f, .88f, .71f, .8f, 1f)
            1 -> setBlockBounds(0f, .2f, .29f, .12f, .8f, .71f)
            2 -> setBlockBounds(.29f, .2f, 0f, .71f, .8f, .12f)
            else -> setBlockBounds(.88f, .2f, .29f, 1f, .8f, .71f)
        }
    }

    override fun getCollisionBoundingBoxFromPool(w: World, x: Int, y: Int, z: Int): AxisAlignedBB {
        setBlockBoundsBasedOnState(w, x, y, z)
        val box = super.getCollisionBoundingBoxFromPool(w, x, y, z)
        if (!panel) {
            val drop = (w.getTileEntity(x, y, z) as? ShadeTile)?.takeUnless { it.kind == AWNING }?.drop ?: 0.0
            val gap = (HOUSING_BOTTOM - drop).coerceAtLeast(0.0)
            when (w.getBlockMetadata(x, y, z)) {
                4 -> box.minZ = z + gap
                5 -> box.maxX = x + 1.0 - gap
                6 -> box.maxZ = z + 1.0 - gap
                7 -> box.minX = x + gap
                else -> box.minY = y + gap
            }
        }
        return box
    }

    override fun onBlockActivated(w: World, x: Int, y: Int, z: Int, p: EntityPlayer,
                                  face: Int, hx: Float, hy: Float, hz: Float): Boolean {
        val wrench = p.heldItem?.let { Utils.isWrench(it) } == true
        val tile = w.getTileEntity(x, y, z) as? ShadeTile
        if (!panel && wrench && tile?.weather?.broken == true) {
            if (!w.isRemote) tile.repairAwning()
        } else if (!panel && wrench && w.getBlockMetadata(x, y, z) in 0..3) {
            if (!w.isRemote) (w.getTileEntity(x, y, z) as? ShadeTile)?.flipWallSide()
        } else if (!panel || wrench) {
            if (!w.isRemote) p.openGui(Eln.instance, GuiHandler.shadeOpen, w, x, y, z)
        } else if (w.isRemote) {
            if (tile == null) return false
            ShadeClient.press(tile, if (hy > .6f) 1 else if (hy < .4f) -1 else 0)
        }
        return true
    }

    override fun breakBlock(w: World, x: Int, y: Int, z: Int, block: Block, meta: Int) {
        if (!w.isRemote && !panel) (w.getTileEntity(x, y, z) as? ShadeTile)?.let {
            it.inventory.getStackInSlot(0)?.let { stack ->
                w.spawnEntityInWorld(EntityItem(w, x + .5, y + .5, z + .5, stack.copy()))
            }
            it.empty(meta)
        }
        super.breakBlock(w, x, y, z, block, meta)
    }
}

// Collision only. The housing renderer draws the continuous surface across cells.
class CurtainBlock(private val roof: Boolean = false, material: Material = Material.iron,
                   private val reverse: Boolean = false) : Block(material) {
    init {
        setBlockUnbreakable()
        setLightOpacity(0)
        setResistance(6000000f)
        setBlockTextureName("iron_block")
    }
    override fun getMobilityFlag() = 2
    override fun isOpaqueCube() = false
    override fun renderAsNormalBlock() = false
    override fun getRenderType() = -1
    override fun quantityDropped(random: Random) = 0
    override fun canCollideCheck(meta: Int, liquids: Boolean) = false
    override fun getCollisionBoundingBoxFromPool(w: World, x: Int, y: Int, z: Int): AxisAlignedBB {
        val meta = w.getBlockMetadata(x, y, z)
        if (roof) return roofBox(x, y, z, meta)
        val orientation = (meta and 1) + if (reverse) 2 else 0
        return curtainBox(x, y, z, orientation, meta)
    }
}

internal fun curtainBox(x: Int, y: Int, z: Int, orientation: Int, meta: Int): AxisAlignedBB {
    val bottom = y + 1.0 - (meta / 2 + 1) / 8.0
    val center = curtainCenter(orientation)
    return if (orientation and 1 == 0)
        AxisAlignedBB.getBoundingBox(x.toDouble(), bottom, z + center - .06, x + 1.0, y + 1.0, z + center + .06)
    else AxisAlignedBB.getBoundingBox(x + center - .06, bottom, z.toDouble(), x + center + .06, y + 1.0, z + 1.0)
}

internal fun roofBox(x: Int, y: Int, z: Int, meta: Int): AxisAlignedBB {
    val dir = ShadeMount.fromMeta(4 + (meta and 3))
    val free = 1.0 - (meta / 4 + 1) / 4.0
    return AxisAlignedBB.getBoundingBox(
        x + if (dir.dx < 0) free else 0.0, y + .74, z + if (dir.dz < 0) free else 0.0,
        x + if (dir.dx > 0) 1.0 - free else 1.0, y + .86, z + if (dir.dz > 0) 1.0 - free else 1.0)
}
