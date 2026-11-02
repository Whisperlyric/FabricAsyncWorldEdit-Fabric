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

import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

public interface FabricPermissionsProvider {

    boolean hasPermission(ServerPlayer player, String permission);

    void registerPermission(String permission);

    class VanillaPermissionsProvider implements FabricPermissionsProvider {

        private final FabricPlatform platform;

        VanillaPermissionsProvider(FabricPlatform platform) {
            this.platform = platform;
        }

        @Override
        public boolean hasPermission(ServerPlayer player, String permission) {
            FabricConfiguration configuration = platform.getConfiguration();
            var server = player.level().getServer();
            boolean singlePlayerOwner = !server.isDedicatedServer()
                && server.isSingleplayerOwner(player.nameAndId());
            boolean operator = server.getPlayerList().isOp(player.nameAndId());
            return configuration.cheatMode
                || singlePlayerOwner
                || operator
                || (configuration.creativeEnable && player.gameMode.getGameModeForPlayer() == GameType.CREATIVE);
        }

        @Override
        public void registerPermission(String permission) {
        }
    }

    /**
     * 经 fabric-api 内置权限模块（fabric-permission-api-v1）查询：权限 mod
     * （LuckPerms Fabric、open-parties-and-claims 等）注册的判定优先生效，
     * 查询不到（null）时回落 fallback（原版 op 判定）。对应官方 WorldEdit
     * fabric 适配层 FabricPermissionsProvider 的 v1 路径。
     *
     * <p>该模块只在较新的 fabric-api 内嵌（实例 26.1.2 用 0.155.3 含 1.0.3；
     * 26.3 聚合反而不含，官方靠自带 jar-in-jar 兜底），故全程反射，
     * {@link #create} 返回 null 表示模块缺失，由调用方回落原版 provider，
     * 避免编译期与三版本运行期的双重耦合。
     */
    class FabricApiPermissionsProvider implements FabricPermissionsProvider {

        private static final Method NODE_OF;
        private static final Method CHECK_PERMISSION;

        static {
            Method nodeOf = null;
            Method check = null;
            try {
                Class<?> nodeClass = Class.forName("net.fabricmc.fabric.api.permission.v1.PermissionNode");
                nodeOf = nodeClass.getMethod("of", String.class, String.class);
                Class<?> ownerClass = Class.forName("net.fabricmc.fabric.api.permission.v1.PermissionContextOwner");
                check = ownerClass.getMethod("checkPermission", nodeClass);
            } catch (ReflectiveOperationException e) {
                // 模块缺失：字段保持 null，create() 返回 null
            }
            NODE_OF = nodeOf;
            CHECK_PERMISSION = check;
        }

        /** 模块可用则返回 provider，否则返回 null（调用方回落原版）。 */
        public static FabricApiPermissionsProvider create(FabricPermissionsProvider fallback) {
            return NODE_OF != null && CHECK_PERMISSION != null
                ? new FabricApiPermissionsProvider(fallback)
                : null;
        }

        private final FabricPermissionsProvider fallback;
        private final Map<String, Object> registeredNodes = new ConcurrentHashMap<>();

        private FabricApiPermissionsProvider(FabricPermissionsProvider fallback) {
            this.fallback = fallback;
        }

        @Override
        public boolean hasPermission(ServerPlayer player, String permission) {
            Object node = registeredNodes.computeIfAbsent(permission, FabricApiPermissionsProvider::createNode);
            if (node == null) {
                return fallback.hasPermission(player, permission);
            }
            try {
                Object result = CHECK_PERMISSION.invoke(player, node);
                return result instanceof Boolean b ? b : fallback.hasPermission(player, permission);
            } catch (ReflectiveOperationException e) {
                return fallback.hasPermission(player, permission);
            }
        }

        @Override
        public void registerPermission(String permission) {
            registeredNodes.computeIfAbsent(permission, FabricApiPermissionsProvider::createNode);
            fallback.registerPermission(permission);
        }

        /**
         * 权限节点形如 {@code worldedit.region.set}，按首个 '.' 拆为
         * Identifier 的 namespace 与 path；出现非法字符（Identifier 仅允许
         * [a-z0-9_.-]，路径另允许 '/'）时返回 null，走 fallback。
         */
        private static Object createNode(String permission) {
            int dot = permission.indexOf('.');
            if (dot < 1 || dot == permission.length() - 1) {
                return null;
            }
            String namespace = sanitize(permission.substring(0, dot), false);
            String path = sanitize(permission.substring(dot + 1), true);
            if (namespace == null || path == null) {
                return null;
            }
            try {
                return NODE_OF.invoke(null, namespace, path);
            } catch (ReflectiveOperationException e) {
                return null;
            }
        }

        private static String sanitize(String part, boolean isPath) {
            String lowered = part.toLowerCase(java.util.Locale.ROOT);
            StringBuilder sb = new StringBuilder(lowered.length());
            for (int i = 0; i < lowered.length(); i++) {
                char c = lowered.charAt(i);
                boolean valid = (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '.'
                    || c == '-' || (isPath && c == '/');
                if (!valid) {
                    return null;
                }
                sb.append(c);
            }
            return sb.toString();
        }
    }
}
