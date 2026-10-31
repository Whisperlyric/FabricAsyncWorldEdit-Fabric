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

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-player edit preferences.
 *
 * <ul>
 *   <li><b>async/sync</b>：方块应用的客户端可见性策略——sync 逐方块即时更新（原版观感），
 *       async 静默写入 + 区块重发包（冻结式批量呈现）。</li>
 *   <li><b>biomeBox</b>：//setbiome 的原版对齐模式。非 null 时只有完全落在盒内
 *       （世界四分坐标）的四分会被应用——对应原版 /fillbiome 的内向量化语义；
 *       null = 外向触碰模式（FAWE 默认）。</li>
 * </ul>
 */
public final class EditModeRegistry {

    private static final Map<UUID, Boolean> ASYNC_BY_PLAYER = new ConcurrentHashMap<>();

    private EditModeRegistry() {
    }

    /**
     * 默认 async：方块静默批量写入 + 分块重发（跳过逐块邻居更新），
     * sync 仅作视觉回退选项（原版逐块观感，带邻居更新，大编辑显著变慢）。
     *
     * <p>playerId 为 null（fast 路径下 actor 上下文不随队列线程传递等场景）
     * 必须直接返回默认值——null 打进 ConcurrentHashMap 会抛 NPE 并中断
     * call()，导致 FAWE 计数成功但方块不落地（2026-10-31 25M 方块事故）。
     */
    public static boolean isAsync(UUID playerId) {
        if (playerId == null) {
            return true;
        }
        return ASYNC_BY_PLAYER.getOrDefault(playerId, true);
    }

    public static void setAsync(UUID playerId, boolean async) {
        ASYNC_BY_PLAYER.put(playerId, async);
    }

}
