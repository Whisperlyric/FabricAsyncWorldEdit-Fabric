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

package com.sk89q.worldedit.fabric.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * 选区显示模式同步（S2C）：服务端选区视图状态变化时推给客户端。
 *
 * @param mode      0=隐藏 1=CUI 2=litematica 风格自绘
 * @param hasRegion false 时客户端应清空自绘选框并清空 CUI 状态
 */
public record SelViewPayload(int mode, boolean hasRegion,
        int minX, int minY, int minZ, int maxX, int maxY, int maxZ)
        implements CustomPacketPayload {

    public static final int MODE_OFF = 0;
    public static final int MODE_CUI = 1;
    public static final int MODE_LITEMATICA = 2;

    public static final Type<SelViewPayload> TYPE = new Type<>(
            Identifier.fromNamespaceAndPath("fawe", "sel_view"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SelViewPayload> CODEC =
            StreamCodec.ofMember(SelViewPayload::write, SelViewPayload::new);

    private SelViewPayload(RegistryFriendlyByteBuf buf) {
        this(buf.readByte(), buf.readBoolean(), buf.readInt(), buf.readInt(), buf.readInt(),
                buf.readInt(), buf.readInt(), buf.readInt());
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeByte(mode);
        buf.writeBoolean(hasRegion);
        buf.writeInt(minX);
        buf.writeInt(minY);
        buf.writeInt(minZ);
        buf.writeInt(maxX);
        buf.writeInt(maxY);
        buf.writeInt(maxZ);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
