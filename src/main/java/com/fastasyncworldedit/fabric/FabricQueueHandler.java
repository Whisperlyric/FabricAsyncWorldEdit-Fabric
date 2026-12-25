package com.fastasyncworldedit.fabric;

import com.fastasyncworldedit.core.queue.IChunkCache;
import com.fastasyncworldedit.core.queue.IChunkGet;
import com.fastasyncworldedit.core.queue.implementation.QueueHandler;
import com.fastasyncworldedit.core.queue.implementation.chunk.ChunkCache;
import com.sk89q.worldedit.world.World;

public class FabricQueueHandler extends QueueHandler {

    @Override
    public void startUnsafe(boolean parallel) {
        // No-op on Fabric for now.
    }

    @Override
    public void endUnsafe(boolean parallel) {
        // No-op on Fabric for now.
    }

    /**
     * Returns a new chunk get cache for every call, i.e. one per queue, instead
     * of one per world. A {@code FabricChunkGet} keeps the pre-edit snapshot it
     * captured for its first edit, so it must not be reused by a later command.
     */
    @Override
    public IChunkCache<IChunkGet> getOrCreateWorldCache(World world) {
        return new ChunkCache<>(world);
    }
}
