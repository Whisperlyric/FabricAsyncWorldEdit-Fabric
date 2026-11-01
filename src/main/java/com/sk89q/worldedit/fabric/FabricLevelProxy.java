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

import com.fastasyncworldedit.core.util.ReflectionUtils;
import com.sk89q.worldedit.fabric.internal.NBTConverter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.TagValueInput;
import org.enginehub.linbus.tree.LinCompoundTag;

import javax.annotation.Nullable;

/**
 * {@code //fixblocks} 计算放置形态时交给方块的"世界"：方块/流体/方块实体读取
 * 全部走 {@link FabricPlacementStateProcessor#getBlockStateAt}（本次编辑的
 * 区块缓冲 + 二次 pass 结果），不触碰真实 ServerLevel——FAWE 工作线程上
 * 读真实世界会逐方块阻塞主线程，且看不到本次编辑中途的状态。
 *
 * <p>经 Unsafe 分配、不执行构造器：未覆写的方法访问的字段均为 null。
 * 移植自上游 PaperweightLevelProxy。
 */
class FabricLevelProxy extends ServerLevel {

    protected ServerLevel serverLevel;
    private FabricPlacementStateProcessor processor;

    @SuppressWarnings("DataFlowIssue")
    private FabricLevelProxy() {
        super(null, null, null, null, null, null, false, 0L, null, false);
        throw new IllegalStateException("Cannot be instantiated");
    }

    static FabricLevelProxy getInstance(ServerLevel serverLevel, FabricPlacementStateProcessor processor) {
        FabricLevelProxy newLevel;
        try {
            newLevel = (FabricLevelProxy) ReflectionUtils.getUnsafe().allocateInstance(FabricLevelProxy.class);
        } catch (InstantiationException e) {
            throw new RuntimeException(e);
        }
        newLevel.processor = processor;
        newLevel.serverLevel = serverLevel;
        return newLevel;
    }

    @Nullable
    @Override
    public BlockEntity getBlockEntity(BlockPos blockPos) {
        if (blockPos.getX() == Integer.MAX_VALUE) {
            return null;
        }
        LinCompoundTag tag = processor.getTileAt(blockPos.getX(), blockPos.getY(), blockPos.getZ());
        if (tag == null) {
            return null;
        }
        BlockState state = getBlockState(blockPos);
        if (!(state.getBlock() instanceof EntityBlock entityBlock)) {
            return null;
        }
        BlockEntity tileEntity = entityBlock.newBlockEntity(blockPos, state);
        if (tileEntity == null) {
            return null;
        }
        tileEntity.loadWithComponents(TagValueInput.create(
                ProblemReporter.DISCARDING, serverLevel.registryAccess(), NBTConverter.toNative(tag)));
        return tileEntity;
    }

    @Override
    public BlockState getBlockState(BlockPos blockPos) {
        if (blockPos.getX() == Integer.MAX_VALUE) {
            return Blocks.AIR.defaultBlockState();
        }
        return FabricAdapter.adapt(processor.getBlockStateAt(blockPos.getX(), blockPos.getY(), blockPos.getZ()));
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        if (pos.getX() == Integer.MAX_VALUE) {
            return Fluids.EMPTY.defaultFluidState();
        }
        return getBlockState(pos).getFluidState();
    }

    @Override
    public boolean isWaterAt(BlockPos pos) {
        if (pos.getX() == Integer.MAX_VALUE) {
            return false;
        }
        return getBlockState(pos).getFluidState().is(FluidTags.WATER);
    }

    @Override
    public int getHeight() {
        return serverLevel.getHeight();
    }

    @Override
    public int getMinY() {
        return serverLevel.getMinY();
    }

    @Override
    public int getMaxY() {
        return serverLevel.getMaxY();
    }

    @Override
    public boolean isInsideBuildHeight(int blockY) {
        return serverLevel.isInsideBuildHeight(blockY);
    }

    @Override
    public boolean isOutsideBuildHeight(BlockPos pos) {
        return serverLevel.isOutsideBuildHeight(pos);
    }

    @Override
    public boolean isOutsideBuildHeight(int blockY) {
        return serverLevel.isOutsideBuildHeight(blockY);
    }

    @Override
    public WorldBorder getWorldBorder() {
        return serverLevel.getWorldBorder();
    }
}
