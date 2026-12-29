package mods.eln.sixnode.electricalentitysensor;

import mods.eln.Eln;
import mods.eln.i18n.I18N;
import mods.eln.item.EntitySensorFilterDescriptor;
import mods.eln.item.IConfigurable;
import mods.eln.misc.Coordinate;
import mods.eln.misc.Direction;
import mods.eln.misc.LRDU;
import mods.eln.misc.Utils;
import mods.eln.node.AutoAcceptInventoryProxy;
import mods.eln.node.NodeBase;
import mods.eln.node.six.SixNode;
import mods.eln.node.six.SixNodeDescriptor;
import mods.eln.node.six.SixNodeElement;
import mods.eln.node.six.SixNodeElementInventory;
import mods.eln.sim.ElectricalLoad;
import mods.eln.sim.ThermalLoad;
import mods.eln.sim.nbt.NbtElectricalGateOutput;
import mods.eln.sim.nbt.NbtElectricalGateOutputProcess;
import mods.eln.sixnode.wirelesssignal.IWirelessSignalTx;
import mods.eln.sixnode.wirelesssignal.tx.WirelessSignalTxElement;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.IInventory;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

public class ElectricalEntitySensorElement extends SixNodeElement implements IWirelessSignalTx, IConfigurable {

    static final byte SET_CHANNEL = 1;
    private String channel = "";
    private final WirelessSignalTxElement.LightningGlitchProcess lightning;

    ElectricalEntitySensorDescriptor descriptor;

    public NbtElectricalGateOutput outputGate = new NbtElectricalGateOutput("outputGate");
    public NbtElectricalGateOutputProcess outputGateProcess = new NbtElectricalGateOutputProcess("outputGateProcess", outputGate);
    public ElectricalEntitySensorSlowProcess slowProcess = new ElectricalEntitySensorSlowProcess(this);

    // Java reports the Kotlin vararg of descriptor classes as an unchecked array creation here.
    @SuppressWarnings("unchecked")
    private AutoAcceptInventoryProxy inventory = (new AutoAcceptInventoryProxy(new SixNodeElementInventory(1, 64, this)))
        .acceptAlways(0, 1, new AutoAcceptInventoryProxy.SimpleItemDropper(sixNode), EntitySensorFilterDescriptor.class);

    public ElectricalEntitySensorElement(SixNode sixNode, Direction side, SixNodeDescriptor descriptor) {
        super(sixNode, side, descriptor);

        electricalLoadList.add(outputGate);
        electricalComponentList.add(outputGateProcess);
        slowProcessList.add(slowProcess);
        lightning = new WirelessSignalTxElement.LightningGlitchProcess(getCoordinate());
        slowProcessList.add(time -> {
            if (!channel.isEmpty()) lightning.process(time);
        });
        this.descriptor = (ElectricalEntitySensorDescriptor) descriptor;
    }

    public static boolean canBePlacedOnSide(Direction side, int type) {
        return true;
    }

    @Override
    public ElectricalLoad getElectricalLoad(LRDU lrdu, int mask) {
        if (front == lrdu.left()) return outputGate;
        return null;
    }

    @Nullable
    @Override
    public ThermalLoad getThermalLoad(@NotNull LRDU lrdu, int mask) {
        return null;
    }

    @Override
    public int getConnectionMask(LRDU lrdu) {
        if (front == lrdu.left()) return NodeBase.maskElectricalOutputGate;
        return 0;
    }

    @Override
    public String multiMeterString() {
        return Utils.plotVolt("U:", outputGate.getVoltage()) + Utils.plotAmpere("I:", outputGate.getCurrent());
    }

    @NotNull
    @Override
    public Map<String, String> getWaila() {
        Map<String, String> info = new HashMap<String, String>();
        info.put(I18N.tr("Entity present"), slowProcess.state ? I18N.tr("Yes") : I18N.tr("No"));
        if (!channel.isEmpty()) info.put(I18N.tr("Channel"), channel);
        if (Eln.config.getBooleanOrElse("ui.waila.easyMode", false)) {
            info.put(I18N.tr("Output voltage"), Utils.plotVolt("", outputGate.getVoltage()));
        }
        return info;
    }

    @NotNull
    @Override
    public String thermoMeterString() {
        return "";
    }

    @Override
    public void initialize() {
    }

    @Override
    public boolean onBlockActivated(EntityPlayer entityPlayer, Direction side, float vx, float vy, float vz) {
        if (onBlockActivatedRotate(entityPlayer)) return true;
        return inventory.take(entityPlayer.getCurrentEquippedItem());
    }

    @Override
    public boolean hasGui() {
        return true;
    }

    @Override
    public IInventory getInventory() {
        if (inventory != null)
            return inventory.getInventory();
        else
            return null;
    }

    @Nullable
    @Override
    public Container newContainer(@NotNull Direction side, @NotNull EntityPlayer player) {
        return new ElectricalEntitySensorContainer(player, inventory.getInventory());
    }

    @Override
    public void inventoryChanged() {
        super.inventoryChanged();
        needPublish();
    }

    private void setChannel(String name) {
        if (name.trim().isEmpty()) name = "";
        if (channel.equals(name)) return;
        if (!channel.isEmpty()) WirelessSignalTxElement.channelRemove(this);
        channel = name;
        if (!channel.isEmpty()) WirelessSignalTxElement.channelRegister(this);
    }

    @Override
    public Coordinate getCoordinate() {
        return sixNode.coordinate;
    }

    @Override
    public int getRange() {
        return Eln.config.getIntOrElse("wireless.transmitter.maxRangeBlocks", 32);
    }

    @Override
    public String getChannel() {
        return channel;
    }

    @Override
    public double getValue() {
        return outputGateProcess.getOutputNormalized() + lightning.glitchOffset;
    }

    @Override
    public void destroy(EntityPlayerMP player) {
        WirelessSignalTxElement.channelRemove(this);
        super.destroy(player);
    }

    @Override
    public void unload() {
        super.unload();
        WirelessSignalTxElement.channelRemove(this);
    }

    @Override
    public void writeToNBT(NBTTagCompound nbt) {
        super.writeToNBT(nbt);
        nbt.setString("channel", channel);
    }

    @Override
    public void readFromNBT(@NotNull NBTTagCompound nbt) {
        super.readFromNBT(nbt);
        setChannel(nbt.getString("channel"));
    }

    @Override
    public void readConfigTool(NBTTagCompound compound, EntityPlayer invoker) {
        NBTTagList channels = compound.getTagList("wirelessChannels", 8);
        if (channels.tagCount() > 0) {
            setChannel(channels.getStringTagAt(0));
            needPublish();
        }
    }

    @Override
    public void writeConfigTool(NBTTagCompound compound, EntityPlayer invoker) {
        NBTTagList channels = new NBTTagList();
        if (!channel.isEmpty()) channels.appendTag(new NBTTagString(channel));
        compound.setTag("wirelessChannels", channels);
    }

    @Override
    public void networkUnserialize(DataInputStream stream) {
        super.networkUnserialize(stream);
        try {
            if (stream.readByte() == SET_CHANNEL) {
                setChannel(stream.readUTF());
                needPublish();
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    @Override
    public void networkSerialize(DataOutputStream stream) {
        super.networkSerialize(stream);
        try {
            stream.writeBoolean(slowProcess.state);
            stream.writeUTF(channel);
            Utils.serialiseItemStack(stream, getInventory().getStackInSlot(ElectricalEntitySensorContainer.filterId));
        } catch (IOException e) {

            e.printStackTrace();
        }
    }
}
