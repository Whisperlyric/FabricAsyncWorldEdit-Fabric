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

import com.sk89q.worldedit.fabric.net.SelViewPayload;
import com.sk89q.worldedit.fabric.net.handler.WECUIPacketHandler;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/**
 * 每玩家的选区显示模式：CUI（默认，包走 WorldEditCUI）/ 隐藏（服务端停发，
 * 客户端清空 CUI 状态）。会话级记忆，重连恢复默认 CUI。
 */
public final class SelViewRegistry {

    public enum Mode {
        OFF, CUI
    }

    private static final Map<UUID, Mode> MODES = new ConcurrentHashMap<>();

    private SelViewRegistry() {
    }

    public static Mode mode(UUID playerId) {
        return MODES.getOrDefault(playerId, Mode.CUI);
    }

    /**
     * 切换模式并立即把新状态推给客户端。切回 CUI 时重新握手 + 重发选区，
     * 让 WorldEditCUI 恢复显示当前选区。
     */
    public static void setMode(ServerPlayer player, Mode mode) {
        MODES.put(player.getUUID(), mode);
        switch (mode) {
            case CUI -> {
                // 重新握手：LocalSession 会重发选区类型与各点，
                // WorldEditCUI 客户端恢复显示当前选区
                WECUIPacketHandler.reinitialize(player);
            }
            case OFF -> sendClear(player);
        }
    }

    private static void sendClear(ServerPlayer player) {
        ServerPlayNetworking.send(player, new SelViewPayload(Mode.OFF.ordinal()));
    }
}
