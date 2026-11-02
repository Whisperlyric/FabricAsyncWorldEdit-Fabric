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

package com.sk89q.worldedit.fabric.mixin;

import com.sk89q.worldedit.fabric.FabricWorldEdit;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * 左键空气（挥动）检测，移植自官方 WorldEdit fabric 适配层的
 * MixinServerGamePacketListenerImpl。Fabric API 没有"左键空气"回调，
 * 只能从挥动包推断：动作包 START_DESTROY_BLOCK 自带一次挥动，先计数
 * 抵消；未被抵消的挥动 = 左键空气，交给 WE 工具链（superpickaxe 等）。
 *
 * 版本适配说明（无需 //#if）：26.3 把 handleAnimate/ServerboundSwingPacket
 * 改名为 handlePunch/ServerboundPunchPacket，但两个名字在各自版本里互斥，
 * {@code method} 多候选写法可让 mixin 自行命中；两版该处理器都先调
 * {@code resetLastActionTime}，以它为注入锚点即全版本稳定；回调不取包
 * 参数即规避包类的改名差异。
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class MixinServerGamePacketListenerImpl {

    @Shadow
    public ServerPlayer player;

    @Unique
    private int fawe$ignoreSwingPackets = 0;

    //#if MC >= 260300
    //$$ @Inject(method = "handlePunch",
    //#else
    @Inject(method = "handleAnimate",
    //#endif
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;resetLastActionTime()V"))
    private void fawe$onSwing(CallbackInfo ci) {
        fawe$handleSwing();
    }

    @Inject(method = "handlePlayerAction", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/server/level/ServerPlayer;resetLastActionTime()V"))
    private void fawe$onPlayerAction(ServerboundPlayerActionPacket packet, CallbackInfo ci) {
        if (packet.getAction() == ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK) {
            fawe$ignoreSwingPackets++;
        }
    }

    @Unique
    private void fawe$handleSwing() {
        if (((AccessorServerPlayerGameMode) this.player.gameMode).isDestroyingBlock()) {
            return;
        }
        if (fawe$ignoreSwingPackets > 0) {
            fawe$ignoreSwingPackets--;
            return;
        }
        FabricWorldEdit mod = FabricWorldEdit.inst;
        if (mod != null) {
            mod.onLeftClickAir(this.player, InteractionHand.MAIN_HAND);
        }
    }
}
