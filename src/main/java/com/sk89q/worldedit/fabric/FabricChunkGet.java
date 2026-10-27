/*
 * WorldEdit, a Minecraft world manipulation toolkit
 * Copyright (C) sk89q <http://www.sk89q.com>
 * Copyright (C) WorldEdit team and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package com.sk89q.worldedit.fabric;

import com.fastasyncworldedit.core.extent.processor.heightmap.HeightMapType;
import com.fastasyncworldedit.core.nbt.FaweCompoundTag;
import com.fastasyncworldedit.core.queue.IChunkSet;
import com.fastasyncworldedit.core.queue.IQueueExtent;
import com.fastasyncworldedit.core.queue.implementation.blocks.CharGetBlocks;
import com.sk89q.worldedit.entity.Entity;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.biome.BiomeType;
import com.sk89q.worldedit.world.block.BaseBlock;
import com.sk89q.worldedit.world.block.BlockState;
import com.sk89q.worldedit.world.block.BlockTypesCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * FAWE IChunkGet backed directly by a Fabric {@link LevelChunk}.
 *
 * <p>Reads are direct; writes are applied in {@link #call}. The queue still
 * runs on the server thread, so {@link LevelChunk} access is safe for the
 * current synchronous path.</p>
 */
public final class FabricChunkGet extends CharGetBlocks {
    private final LevelChunk chunk;
    private boolean createCopy;

    public FabricChunkGet(LevelChunk chunk) {
        super(chunk.getMinY() >> 4, chunk.getMaxY() >> 4);
        this.chunk = chunk;
    }

    // FAWE chunk-API convention: x/z are CHUNK-LOCAL (0..15) and y is WORLD.
    // The NMS LevelChunk accessors want world coordinates, hence the base offsets.

    @Override
    public char[] load(int layer) {
        // History/undo captures read the applied layers through load(); the parent
        // would hand back an empty air-filled array, so fill it from the live chunk.
        char[] data = super.load(layer);
        int offset = layer - getMinSectionPosition();
        LevelChunkSection[] sections = chunk.getSections();
        if (offset < 0 || offset >= sections.length) {
            return data;
        }
        LevelChunkSection section = sections[offset];
        if (section == null || section.hasOnlyAir()) {
            return data;
        }
        for (int i = 0; i < 4096; i++) {
            BlockState state = FabricAdapter.adapt(
                    section.getBlockState(i & 15, (i >> 8) & 15, (i >> 4) & 15));
            data[i] = state.getOrdinalChar();
        }
        return data;
    }

    @Override
    public BlockState getBlock(int x, int y, int z) {
        BlockPos pos = new BlockPos(baseX() + x, y, baseZ() + z);
        return FabricAdapter.adapt(chunk.getBlockState(pos));
    }

    @Override
    public BaseBlock getFullBlock(int x, int y, int z) {
        BlockPos pos = new BlockPos(baseX() + x, y, baseZ() + z);
        BlockEntity blockEntity = chunk.getBlockEntity(pos);
        if (blockEntity != null) {
            return FabricAdapter.adapt(blockEntity);
        }
        return getBlock(x, y, z).toBaseBlock();
    }

    @Override
    public BiomeType getBiomeType(int x, int y, int z) {
        return FabricAdapter.adapt(chunk.getNoiseBiome(x >> 2, y >> 2, z >> 2).value());
    }

    @Override
    public int getSkyLight(int x, int y, int z) {
        return chunk.getLevel().getLightEngine()
            .getLayerListener(LightLayer.SKY)
            .getLightValue(new BlockPos(baseX() + x, y, baseZ() + z));
    }

    @Override
    public int getEmittedLight(int x, int y, int z) {
        return chunk.getLevel().getLightEngine()
            .getLayerListener(LightLayer.BLOCK)
            .getLightValue(new BlockPos(baseX() + x, y, baseZ() + z));
    }

    private int baseX() {
        return chunk.getPos().getMinBlockX();
    }

    private int baseZ() {
        return chunk.getPos().getMinBlockZ();
    }

    @Override
    public int[] getHeightMap(HeightMapType type) {
        Heightmap.Types nativeType = switch (type) {
            case MOTION_BLOCKING -> Heightmap.Types.MOTION_BLOCKING;
            case MOTION_BLOCKING_NO_LEAVES -> Heightmap.Types.MOTION_BLOCKING_NO_LEAVES;
            case OCEAN_FLOOR -> Heightmap.Types.OCEAN_FLOOR;
            case WORLD_SURFACE -> Heightmap.Types.WORLD_SURFACE;
        };
        int[] map = new int[256];
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                map[z * 16 + x] = chunk.getHeight(nativeType, x, z);
            }
        }
        return map;
    }

    @Override
    public <T extends java.util.concurrent.Future<T>> T call(
        IQueueExtent<? extends com.fastasyncworldedit.core.queue.IChunk> owner,
        IChunkSet set,
        Runnable finalize
    ) {
        java.util.UUID actor = currentActorUuid();
        boolean async = EditModeRegistry.isAsync(actor);
        // 26.x client sync only happens in ServerLevel.setBlock (block + BE data +
        // light + neighbor flags) — direct LevelChunk writes never notify clients.
        // All application therefore runs on the server thread through that entry.
        int flags = async ? 2 : 3; // 2 = send to clients, 3 = + neighbor updates
        int minSection = set.getMinSectionPosition();
        int maxSection = set.getMaxSectionPosition();

        record Pending(BlockPos pos, BlockState state) {}
        List<Pending> pending = new ArrayList<>();
        for (int section = minSection; section <= maxSection; section++) {
            if (!set.hasSection(section)) {
                continue;
            }
            int sectionY = section << 4;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        int worldY = sectionY + y;
                        // IChunkSet uses chunk-local x/z; y is world.
                        BlockState state = set.getBlock(x, worldY, z);
                        // Untouched slots are filled with the __RESERVED__ sentinel ordinal (0) —
                        // distinct from explicitly written air (ordinal 1), so air writes are
                        // preserved. Only skip the sentinel.
                        if (state == null
                                || state.getOrdinal() == BlockTypesCache.ReservedIDs.__RESERVED__) {
                            continue;
                        }
                        pending.add(new Pending(new BlockPos(baseX() + x, worldY, baseZ() + z), state));
                    }
                }
            }
        }

        if (!pending.isEmpty()) {
            ServerLevel level = (ServerLevel) chunk.getLevel();
            List<Pending> apply = List.copyOf(pending);
            level.getServer().execute(() -> {
                for (Pending p : apply) {
                    level.setBlock(p.pos(), FabricAdapter.adapt(p.state()), flags);
                }
                if (async) {
                    ChunkPackets.resend(chunk);
                }
                if (finalize != null) {
                    finalize.run();
                }
            });
        } else if (finalize != null) {
            finalize.run();
        }
        @SuppressWarnings({"unchecked", "rawtypes"})
        T future = (T) (java.util.concurrent.Future) CompletableFuture.completedFuture(null);
        return future;
    }

    /** The acting player of the command that triggered this apply, if attributable. */
    private static java.util.UUID currentActorUuid() {
        var actor = com.sk89q.worldedit.session.request.Request.request().getActor();
        return actor instanceof FabricPlayer fabricPlayer ? fabricPlayer.getUniqueId() : null;
    }

    @Override
    public FaweCompoundTag entity(UUID uuid) {
        return null;
    }

    @Override
    public Set<Entity> getFullEntities() {
        return Collections.emptySet();
    }

    @Override
    public boolean isCreateCopy() {
        return createCopy;
    }

    @Override
    public int setCreateCopy(boolean createCopy) {
        this.createCopy = createCopy;
        return 0;
    }

    @Override
    public void setLightingToGet(char[][] lighting, int startSectionIndex, int endSectionIndex) {
        // LevelChunk lighting is read directly.
    }

    @Override
    public void setSkyLightingToGet(char[][] lighting, int startSectionIndex, int endSectionIndex) {
        // LevelChunk lighting is read directly.
    }

    @Override
    public void setHeightmapToGet(HeightMapType type, int[] heightMap) {
        // LevelChunk heightmaps are read directly.
    }

    @Override
    public int getMaxY() {
        return chunk.getMaxY();
    }

    @Override
    public int getMinY() {
        return chunk.getMinY();
    }

    @Override
    public boolean hasSection(int section) {
        int index = section - (chunk.getMinY() >> 4);
        LevelChunkSection[] sections = chunk.getSections();
        if (index < 0 || index >= sections.length) {
            return false;
        }
        LevelChunkSection chunkSection = sections[index];
        return chunkSection != null && !chunkSection.hasOnlyAir();
    }

    @Override
    public Map<BlockVector3, FaweCompoundTag> tiles() {
        return Collections.emptyMap();
    }

    @Override
    public FaweCompoundTag tile(int x, int y, int z) {
        return null;
    }

    @Override
    public Collection<FaweCompoundTag> entities() {
        return Collections.emptyList();
    }

    @Override
    public void removeSectionLighting(int section, boolean sky) {
        // No-op for now.
    }

    @Override
    public boolean trim(boolean aggressive, int section) {
        return false;
    }

    @Override
    public boolean trim(boolean aggressive) {
        return false;
    }

    @Override
    public int getSectionCount() {
        return chunk.getSections().length;
    }

    @Override
    public int getMaxSectionPosition() {
        return chunk.getMaxY() >> 4;
    }

    @Override
    public int getMinSectionPosition() {
        return chunk.getMinY() >> 4;
    }

    @Override
    public int getX() {
        return chunk.getPos().x();
    }

    @Override
    public int getZ() {
        return chunk.getPos().z();
    }

    @Override
    public void optimize() {
        // No-op for the direct LevelChunk reader.
    }

    @Override
    public void recycle() {
        // No-op for the direct LevelChunk reader.
    }

    @Nullable
    public LevelChunk chunk() {
        return chunk;
    }
}
