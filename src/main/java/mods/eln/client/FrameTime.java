package mods.eln.client;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent.Phase;
import cpw.mods.fml.common.gameevent.TickEvent.RenderTickEvent;
import mods.eln.misc.Utils;
import mods.eln.node.NodeBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.world.World;

import java.util.Iterator;

public class FrameTime {
    static FrameTime instance;

    public FrameTime() {
        instance = this;
        FMLCommonHandler.instance().bus().register(this);
    }

    public void init() {
        //	NodeBlockEntity.nodeAddedList.clear();
    }

    public void stop() {
        //	NodeBlockEntity.nodeAddedList.clear();
    }

    public static float get2() {
        if (Utils.isGameInPause())
            return 0f;
        return Math.min(0.1f, instance.deltaT);
    }

    public static float getNotCaped2() {
        float value = get2();
        return value;
    }

    float deltaT = 0.02f;
    long oldNanoTime = 0;
    boolean boot = true;
    private int previousChunks;

    @SubscribeEvent
    public void tick(RenderTickEvent event) {
        mods.eln.ElnProfiler.Window profile = mods.eln.ElnProfiler.client;
        if (event.phase != Phase.START) {
            AdvancedRender.end();
            if (profile.getActive()) {
                int chunks = net.minecraft.client.renderer.WorldRenderer.chunksUpdated;
                profile.count(0, Math.max(0, chunks - previousChunks));
                profile.end();
            }
            return;
        }
        profile.begin(System.nanoTime());
        AdvancedRender.begin();
        if (profile.getActive()) previousChunks = net.minecraft.client.renderer.WorldRenderer.chunksUpdated;

        long nanoTime = System.nanoTime();

        if (boot) {
            boot = false;
        } else {
            deltaT = (nanoTime - oldNanoTime) * 0.000000001f;
            //	Utils.println(deltaT);
        }
        oldNanoTime = nanoTime;
        Iterator<NodeBlockEntity> i = NodeBlockEntity.clientList.iterator();
        World w = Minecraft.getMinecraft().theWorld;
        SectionModels.begin(w);
        mods.eln.sixnode.plc.TubeShader.update(w, nanoTime, event.renderTickTime);
        if (profile.getAdvanced()) {
            profile.sample("tubeUpdateNs", System.nanoTime() - nanoTime);
            profile.sample("clientNodes", NodeBlockEntity.clientList.size());
        }

        if (!Utils.isGameInPause()) {
            float deltaTcaped = getNotCaped2();
            while (i.hasNext()) {
                NodeBlockEntity e = i.next();
                if (e.getWorldObj() != w) {
                    i.remove();
                    continue;
                }
                if (profile.getAdvanced()) {
                    long start = System.nanoTime();
                    e.clientRefresh(deltaTcaped);
                    profile.sample(e.getClass().getName(), System.nanoTime() - start);
                } else {
                    e.clientRefresh(deltaTcaped);
                }
            }
            if (profile.getActive()) profile.addTime(1, System.nanoTime() - nanoTime);
        }
    }
}
