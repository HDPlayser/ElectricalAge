package mods.eln.client;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.IWorldAccess;

/** Forward terrain and lighting updates only. */
public abstract class ModelUpdates implements IWorldAccess {
    @Override public void markBlockForUpdate(int x, int y, int z) {
        markBlockRangeForRenderUpdate(x, y, z, x, y, z);
    }

    @Override public void markBlockForRenderUpdate(int x, int y, int z) {
        markBlockForUpdate(x, y, z);
    }

    @Override public void playSound(String p0, double p1, double p2, double p3, float p4, float p5) {}
    @Override public void playSoundToNearExcept(EntityPlayer p0, String p1, double p2, double p3, double p4, float p5, float p6) {}
    @Override public void spawnParticle(String p0, double p1, double p2, double p3, double p4, double p5, double p6) {}
    @Override public void onEntityCreate(Entity p0) {}
    @Override public void onEntityDestroy(Entity p0) {}
    @Override public void playRecord(String p0, int p1, int p2, int p3) {}
    @Override public void broadcastSound(int p0, int p1, int p2, int p3, int p4) {}
    @Override public void playAuxSFX(EntityPlayer p0, int p1, int p2, int p3, int p4, int p5) {}
    @Override public void destroyBlockPartially(int p0, int p1, int p2, int p3, int p4) {}
    @Override public void onStaticEntitiesChanged() {}
}
