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

package com.sk89q.worldedit.fabric.internal;

import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Open Parties and Claims（区块领地）的编辑准入判定，经官方静态入口
 * {@code OpenPACServerAPI.get(server)} → {@code IChunkProtectionAPI
 * .hasChunkAccess(uuid, dim, cx, cz)}（含个人领地/party 共享/信任组判定）。
 *
 * <p>整条链反射实现：OPAC 是可选 mod，未安装/未初始化时一律放行。
 * 判定缓存到方法调用级，无每方块开销（call() 每区块一次）。
 */
public final class OpacGuard {

    private static volatile boolean probed;
    private static Method openApiGet;
    private static Method chunkProtectionGetter;
    private static Method hasChunkAccess;

    private OpacGuard() {
    }

    private static boolean probe() {
        if (probed) {
            return openApiGet != null;
        }
        probed = true;
        try {
            Class<?> serverApi = Class.forName("xaero.pac.common.server.api.OpenPACServerAPI");
            openApiGet = serverApi.getMethod("get", MinecraftServer.class);
            Class<?> protectionApi = Class.forName(
                    "xaero.pac.common.server.claims.protection.api.IChunkProtectionAPI");
            Class<?> serverDataApi = Class.forName("xaero.pac.common.server.IServerDataAPI");
            chunkProtectionGetter = serverDataApi.getMethod("getChunkProtection");
            hasChunkAccess = protectionApi.getMethod("hasChunkAccess",
                    UUID.class, Identifier.class, int.class, int.class);
            return true;
        } catch (ReflectiveOperationException | NoClassDefFoundError e) {
            // OPAC 未安装
            return false;
        }
    }

    /** OPAC 是否已接入（可用于提示/开关）。 */
    public static boolean available() {
        return probe();
    }

    /**
     * 判定 {@code playerId} 在 {@code level} 的 {@code (chunkX, chunkZ)} 区块是否
     * 允许编辑。
     *
     * @return true=允许（或 OPAC 未安装/判定失败，保守放行）
     */
    public static boolean allows(ServerLevel level, UUID playerId, int chunkX, int chunkZ) {
        if (!probe()) {
            return true;
        }
        try {
            MinecraftServer server = level.getServer();
            Object protection = chunkProtectionGetter.invoke(openApiGet.invoke(null, server));
            Identifier dim = level.dimension().identifier();
            return (Boolean) hasChunkAccess.invoke(protection, playerId, dim, chunkX, chunkZ);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return true;
        }
    }
}
