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

import com.sk89q.worldedit.world.registry.BlockMaterial;
import com.sk89q.worldedit.world.registry.PassthroughBlockMaterial;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;

import javax.annotation.Nullable;

/**
 * Fabric block material that pulls as much info as possible from the Minecraft
 * Material, and passes the rest to another implementation, typically the
 * bundled block info.
 */
public class FabricBlockMaterial extends PassthroughBlockMaterial {

    private final BlockState block;

    public FabricBlockMaterial(BlockState block, @Nullable BlockMaterial secondary) {
        super(secondary);
        this.block = block;
    }

    @Override
    public boolean isAir() {
        return block.isAir() || super.isAir();
    }

    @Override
    public boolean isOpaque() {
        return block.canOcclude();
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean isLiquid() {
        return block.liquid();
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean isSolid() {
        return block.isSolid();
    }

    @Override
    public boolean isFragileWhenPushed() {
        return false;
    }

    @Override
    public boolean isUnpushable() {
        return false;
    }

    @Override
    @SuppressWarnings("deprecation")
    public boolean isMovementBlocker() {
        return false;
    }

    @Override
    public boolean isBurnable() {
        return block.ignitedByLava();
    }

    @Override
    public boolean isToolRequired() {
        return block.requiresCorrectToolForDrops();
    }

    @Override
    public boolean isReplacedDuringPlacement() {
        return block.canBeReplaced();
    }

    /**
     * 不得回落到 bundled JSON（FAWE 内置注册表停留在 1.21.4 数据版本，
     * 告示牌标记为 false、26.x 新方块如铜箱子缺失）——FAWE 剪贴板读回
     * （toBaseBlock）以 hasContainer() 门控 tile/NBT 重新挂载，漏判会静默
     * 丢失告示牌文字与箱子内容物。以原版 EntityBlock 为准。
     */
    @Override
    public boolean hasContainer() {
        return this.block.getBlock() instanceof EntityBlock;
    }

}
