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

package com.sk89q.worldedit.fabric.client;

import com.sk89q.worldedit.fabric.net.SelViewPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;

/**
 * 隐藏模式（{@code /faweselmode hide}）的客户端配合：收到服务端模式包后，
 * 若非 CUI 模式则反射清空 WorldEditCUI 的会话状态使其停画；切回 CUI 模式
 * 时由服务端重新握手并重发选区，WorldEditCUI 自动恢复。
 */
public final class CuiHideSync {

    private static volatile int mode = SelViewPayload.MODE_CUI;
    private static volatile boolean cuiCleared;

    private CuiHideSync() {
    }

    public static void init() {
        ClientPlayNetworking.registerGlobalReceiver(SelViewPayload.TYPE,
                (payload, context) -> apply(payload));
    }

    private static void apply(SelViewPayload payload) {
        mode = payload.mode();
        if (mode != SelViewPayload.MODE_CUI) {
            // CUI 包已被服务端停发，清掉客户端残留的旧选区数据
            clearCuiState();
        } else {
            cuiCleared = false;
        }
    }

    private static void clearCuiState() {
        if (cuiCleared || !FabricLoader.getInstance().isModLoaded("worldeditcui")) {
            return;
        }
        cuiCleared = true;
        try {
            Class<?> fabMod = Class.forName("org.enginehub.worldeditcui.fabric.FabricModWorldEditCUI");
            Object instance = fabMod.getMethod("getInstance").invoke(null);
            Object controller = fabMod.getMethod("getController").invoke(instance);
            controller.getClass().getMethod("clear").invoke(controller);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // CUI 未安装或内部结构变化：无可清理，静默
        }
    }
}
