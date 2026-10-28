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
 * Per-player edit visibility mode.
 *
 * <ul>
 *   <li><b>sync</b> (default): every applied block is flagged for immediate client
 *       update — vanilla WorldEdit feel.</li>
 *   <li><b>async</b>: writes are silent ({@code flag 0}) and each touched chunk is
 *       re-sent as a full chunk+light packet once its apply completes — batched,
 *       freeze-update style presentation for large edits.</li>
 * </ul>
 */
public final class EditModeRegistry {

    private static final Map<UUID, Boolean> ASYNC_BY_PLAYER = new ConcurrentHashMap<>();

    private EditModeRegistry() {
    }

    public static boolean isAsync(UUID playerId) {
        return playerId != null && ASYNC_BY_PLAYER.getOrDefault(playerId, false);
    }

    public static void setAsync(UUID playerId, boolean async) {
        ASYNC_BY_PLAYER.put(playerId, async);
    }
}
