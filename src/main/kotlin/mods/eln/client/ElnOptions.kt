package mods.eln.client

import cpw.mods.fml.client.GuiIngameModOptions
import cpw.mods.fml.client.IModGuiFactory
import cpw.mods.fml.client.IModGuiFactory.RuntimeOptionCategoryElement
import cpw.mods.fml.common.eventhandler.SubscribeEvent
import mods.eln.Eln
import mods.eln.i18n.I18N.tr
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiButton
import net.minecraft.client.gui.GuiScreen
import net.minecraftforge.client.event.GuiScreenEvent
import net.minecraftforge.common.config.ConfigElement
import net.minecraftforge.common.config.Property
import cpw.mods.fml.client.config.GuiConfig

class ElnGuiFactory : IModGuiFactory {
    override fun initialize(minecraftInstance: Minecraft) {}
    override fun mainConfigGuiClass() = ElnOptions::class.java
    override fun runtimeGuiCategories() = emptySet<RuntimeOptionCategoryElement>()
    override fun getHandlerFor(element: RuntimeOptionCategoryElement) = null
}

// Forge 1.7.10's pause menu does not consult the mod GUI factory.
object ElnOptionsButton {

    private class OptionsButton(screen: GuiScreen) :
        GuiButton(0xE17, screen.width - 156, 38, 146, 20, tr("Electrical Age"))

    @SubscribeEvent
    fun init(event: GuiScreenEvent.InitGuiEvent.Post) {
        if (event.gui is GuiIngameModOptions) event.buttonList.add(OptionsButton(event.gui))
    }

    @SubscribeEvent
    fun open(event: GuiScreenEvent.ActionPerformedEvent.Pre) {
        if (event.button is OptionsButton) {
            event.isCanceled = true
            Minecraft.getMinecraft().displayGuiScreen(ElnOptions(event.gui))
        }
    }
}

private fun options(): Map<String, Property> {
    val config = Eln.config
    fun option(path: String, label: String): Pair<String, Property> {
        val default = config.defaultFor(path)
        val type = when (default) {
            is Boolean -> Property.Type.BOOLEAN
            is Double -> Property.Type.DOUBLE
            else -> error(path)
        }
        val property = Property(label, config.readPath(path).toString(), type)
        property.setDefaultValue(default.toString())
        if (default is Double) property.setMinValue(0.000001).setMaxValue(1000000.0)
        return path to property
    }
    return linkedMapOf(
        option("gameplay.hazards.conductorMelting", tr("Cable conductors can melt")),
        option("gameplay.hazards.insulationBurnout", tr("Cable insulation can burn off")),
        option("gameplay.hazards.cableExplosions", tr("Cable and component explosions")),
        option("gameplay.hazards.shaftExplosions", tr("Shaft, crank and turbine explosions")),
        option("gameplay.hazards.explosionsEnabled", tr("Other machine explosions")),
        option("simulation.watchdog.destruction.shaftMismatch", tr("Damage from mismatched shaft speeds")),
        option("simulation.watchdog.destruction.current", tr("Destruction by overcurrent")),
        option("simulation.watchdog.destruction.voltage", tr("Destruction by overvoltage")),
        option("simulation.watchdog.destruction.thermal", tr("Destruction by overheating")),
        option("simulation.watchdog.destruction.resistorHeat", tr("Resistor heat damage")),
        option("simulation.watchdog.destruction.shaftSpeed", tr("Shaft overspeed damage")),
        option("balance.integrationConversion.wattsToEu", tr("EU per watt")),
        option("balance.integrationConversion.wattsToRf", tr("RF per watt")),
        option("balance.integrationConversion.wattsToOc", tr("OpenComputers energy per watt")),
        option("balance.cables.powerFactor", tr("Cable capacity multiplier")),
        option("balance.storage.batteryCapacityFactor", tr("Battery capacity multiplier")),
        option("balance.generators.solarPanelPowerFactor", tr("Solar panel output multiplier")),
        option("balance.generators.windTurbinePowerFactor", tr("Wind turbine output multiplier")),
        option("balance.generators.waterTurbinePowerFactor", tr("Water turbine output multiplier")),
        option("balance.generators.steamBoilerOutputFactor", tr("Steam boiler output multiplier")),
        option("balance.generators.heatTurbinePowerFactor", tr("Heat turbine output multiplier")),
        option("balance.generators.fuelGeneratorPowerFactor", tr("Fuel generator output multiplier")),
        option("gameplay.cables.creativeFreeLength", tr("Free cables in creative mode")),
        option("world.poles.directPlacementEnabled", tr("Direct pole placement"))
    )
}

private fun optionsHint() = tr("Applies immediately in singleplayer. Servers use their own settings.")

class ElnOptions private constructor(parent: GuiScreen, private val settings: Map<String, Property>) :
    GuiConfig(parent, settings.values.map { ConfigElement<Any>(it) }, Eln.MODID, false, false,
        tr("Electrical Age"), optionsHint()) {
    constructor(parent: GuiScreen) : this(parent, options())

    override fun actionPerformed(button: GuiButton) {
        super.actionPerformed(button)
        if (button.id != 2000) return
        val changed = settings.filterValues { it.hasChanged() }.mapValues { (path, property) ->
            when (property.type) {
                Property.Type.BOOLEAN -> property.boolean
                Property.Type.DOUBLE -> property.double
                else -> error(path)
            }
        }
        Eln.config.applyOptions(changed.filterValues { it !is Double || (it.isFinite() && it > 0) })
    }
}
