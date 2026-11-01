/*
 * WorldEdit, a Minecraft world manipulation toolkit
 * Copyright (C) sk89q <http://www.sk89q.com>
 * Copyright (C) WorldEdit team and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.sk89q.worldedit.fabric;

import com.fastasyncworldedit.core.extent.processor.PlacementStateProcessor;
import com.sk89q.worldedit.extent.Extent;
import com.sk89q.worldedit.function.mask.BlockTypeMask;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.Vector3;
import com.sk89q.worldedit.regions.Region;
import com.sk89q.worldedit.util.Direction;
import com.sk89q.worldedit.world.World;
import com.sk89q.worldedit.world.block.BlockTypesCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * {@code //fixblocks} 的方块状态修正处理器（Fabric 版）：对选区内每个方块，
 * 按"该方块刚被玩家放置"的语义重算其放置形态（楼梯朝向/下半上半、栅栏墙
 * 连接、柱向等），使编辑后自动获得正确的连接状态。
 *
 * <p>移植自官方 worldedit-fabric/Bukkit 的 PaperweightPlacementStateProcessor。
 */
public class FabricPlacementStateProcessor extends PlacementStateProcessor {

    private final ServerLevel serverLevel;

    public FabricPlacementStateProcessor(Extent extent, BlockTypeMask mask, Region region) {
        super(extent, mask, region);
        this.serverLevel = resolveServerLevel(extent);
    }

    private FabricPlacementStateProcessor(Extent extent, BlockTypeMask mask,
            Map<SecondPass, Character> postCompleteSecondPasses,
            ThreadLocal<PlacementStateProcessor> threadProcessors, Region region,
            AtomicBoolean finished) {
        super(extent, mask, postCompleteSecondPasses, threadProcessors, region, finished);
        this.serverLevel = resolveServerLevel(extent);
    }

    private static ServerLevel resolveServerLevel(Extent extent) {
        World world = getWorldFromExtent(extent);
        if (world instanceof FabricWorld fabricWorld
                && fabricWorld.getWorld() instanceof ServerLevel serverLevel) {
            return serverLevel;
        }
        throw new UnsupportedOperationException(
                "Server world is required for PlacementStateProcessor but none found in given extent.");
    }

    @Override
    protected char getStateAtFor(int x, int y, int z,
            com.sk89q.worldedit.world.block.BlockState state,
            Vector3 clickPos, Direction clickedFaceDirection,
            BlockVector3 clickedBlock) {
        var nmsBlock = FabricAdapter.adapt(state.getBlockType());

        var side = net.minecraft.core.Direction.valueOf(clickedFaceDirection.toString());
        var hit = new BlockHitResult(
                new Vec3(clickedBlock.x() + 0.5, clickedBlock.y() + 0.5, clickedBlock.z() + 0.5),
                side, new BlockPos(clickedBlock.x(), clickedBlock.y(), clickedBlock.z()), false);

        List<ServerPlayer> players = serverLevel.players();
        ServerPlayer player = players.isEmpty() ? null : players.get(0);
        if (player == null) {
            return BlockTypesCache.ReservedIDs.AIR;
        }

        var ctx = new BlockPlaceContext(player, InteractionHand.MAIN_HAND,
                ItemStack.EMPTY, hit);
        var newState = nmsBlock.getStateForPlacement(ctx);

        return newState == null
                ? BlockTypesCache.ReservedIDs.AIR
                : FabricAdapter.adapt(newState).getOrdinalChar();
    }

    @Override
    public FabricPlacementStateProcessor fork() {
        return new FabricPlacementStateProcessor(extent, mask, region);
    }

    @Override
    public Extent construct(Extent child) {
        return child == extent ? this : new FabricPlacementStateProcessor(child, mask, region);
    }
}
