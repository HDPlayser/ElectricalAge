package mods.eln.sixnode.electricalentitysensor;

import mods.eln.gui.GuiContainerEln;
import mods.eln.gui.GuiHelperContainer;
import mods.eln.gui.GuiTextFieldEln;
import mods.eln.gui.IGuiObject;
import mods.eln.i18n.I18N;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;

public class ElectricalEntitySensorGui extends GuiContainerEln {

    private final ElectricalEntitySensorRender render;
    private GuiTextFieldEln channel;

    public ElectricalEntitySensorGui(EntityPlayer player, IInventory inventory, ElectricalEntitySensorRender render) {
        super(new ElectricalEntitySensorContainer(player, inventory));
        this.render = render;
    }

    @Override
    public void initGui() {
        super.initGui();
        channel = newGuiTextField(32, 10, 136);
        channel.setText(render.channel);
        channel.setComment(0, I18N.tr("Specify the channel"));
    }

    @Override
    public void guiObjectEvent(IGuiObject object) {
        if (object == channel) {
            render.clientSetString(ElectricalEntitySensorElement.SET_CHANNEL, channel.getText());
        }
        super.guiObjectEvent(object);
    }

    @Override
    protected GuiHelperContainer newHelper() {
        return new GuiHelperContainer(this, 176, 166 - 52, 8, 84 - 52);
    }
}
