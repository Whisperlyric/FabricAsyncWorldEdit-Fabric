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

package com.sk89q.worldedit.fabric.net.handler;

import com.sk89q.worldedit.LocalSession;
import com.sk89q.worldedit.fabric.FabricAdapter;
import com.sk89q.worldedit.fabric.FabricPlayer;
import com.sk89q.worldedit.fabric.FabricWorldEdit;
import com.sk89q.worldedit.internal.cui.CUIEvent;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.Context;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import org.enginehub.worldeditcui.protocol.CUIPacket;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Server side of the WorldEdit CUI protocol, wired through the shared
 * {@code worldeditcui_protocol} mod (same dependency the official WorldEdit
 * 26.x build declares). That mod is an OPTIONAL dependency; its entrypoint
 * registers the {@code worldedit:cui} payload channels, possibly <i>after</i>
 * ours runs — so a failed eager registration is retried on the first player
 * connection instead of taking the whole platform down.
 *
 * <p>All {@link CUIPacket} references live in this class only: {@link FabricPlayer}
 * calls {@link #dispatch(ServerPlayer, CUIEvent)}, which is guarded by
 * {@link #isAvailable()} so the class never loads CUIPacket when the protocol
 * mod is absent.</p>
 */
public final class WECUIPacketHandler {
    private static final boolean AVAILABLE =
            FabricLoader.getInstance().isModLoaded("worldeditcui_protocol");

    private static final AtomicBoolean REGISTERED = new AtomicBoolean();

    private WECUIPacketHandler() {
    }

    /** True when the CUI protocol mod is loaded and CUI events can be dispatched. */
    public static boolean isAvailable() {
        return AVAILABLE;
    }

    public static void init() {
        if (!AVAILABLE) {
            return;
        }
        // Fast path: protocol mod already registered its channels.
        if (tryRegisterReceiver()) {
            return;
        }
        // Otherwise retry once the network stack is definitely up.
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            if (REGISTERED.compareAndSet(false, true)) {
                try {
                    registerReceiver();
                } catch (IllegalArgumentException ignored) {
                    REGISTERED.set(false);
                }
            }
        });
    }

    /** Sends a CUI event to the player; no-op when the protocol mod is absent. */
    public static void dispatch(ServerPlayer player, CUIEvent event) {
        if (!AVAILABLE) {
            return;
        }
        ServerPlayNetworking.send(player, new CUIPacket(event.getTypeId(), event.getParameters()));
    }

    private static boolean tryRegisterReceiver() {
        try {
            registerReceiver();
            REGISTERED.set(true);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static void registerReceiver() {
        ServerPlayNetworking.registerGlobalReceiver(CUIPacket.TYPE, (packet, context) -> {
            ServerPlayer player = context.player();
            LocalSession session = FabricWorldEdit.inst.getSession(player);
            FabricPlayer actor = FabricAdapter.adaptPlayer(player);
            StringBuilder text = new StringBuilder(packet.eventType());
            for (String arg : packet.args()) {
                text.append('|').append(arg);
            }
            session.handleCUIInitializationMessage(text.toString(), actor);
        });
    }
}
