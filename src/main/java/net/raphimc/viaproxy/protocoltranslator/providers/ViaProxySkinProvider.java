/*
 * This file is part of ViaProxy - https://github.com/RaphiMC/ViaProxy
 * Copyright (C) 2021-2026 RK_01/RaphiMC and contributors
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
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package net.raphimc.viaproxy.protocoltranslator.providers;

import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.protocols.v26_3to26_4.packet.ClientboundPackets26_4;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.raphimc.viabedrock.protocol.BedrockProtocol;
import net.raphimc.viabedrock.protocol.model.SkinData;
import net.raphimc.viabedrock.protocol.provider.SkinProvider;
import net.raphimc.viabedrock.protocol.types.primitive.ImageType;
import net.raphimc.viaproxy.ViaProxy;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Sends only render data on the VFPP skin channel. */
public final class ViaProxySkinProvider extends SkinProvider {
    private static final String CHANNEL = "peaks:bedrock_skin_v1";
    static final int MAX_BYTES = 4 * 1024 * 1024;
    static final int CHUNK = 512 * 1024;
    private static final ImageType IMAGE = new ImageType(2048);

    @Override
    public void setSkin(final UserConnection user, final UUID playerUuid, final SkinData skin) {
        super.setSkin(user, playerUuid, skin);
        // VFPP suppresses channel announcements in privacy mode. Keep the skin feed
        // one-way and confined to the matching Java wire version.
        if (!ProtocolVersion.v26_4_1.equals(user.getProtocolInfo().protocolVersion())
                || playerUuid.equals(user.getProtocolInfo().getUuid())
                || !ViaProxy.getConfig().getProxy().shouldForwardBedrockSkins()) return;

        // A single setSkin call sends consecutive fragments on the connection event loop.
        // Never include login claims, platform IDs, persona purchase data, or download URLs.
        final ByteBuf body = Unpooled.buffer(16384, MAX_BYTES);
        try {
            try {
                encode(body, skin);
            } catch (IllegalArgumentException | IndexOutOfBoundsException invalid) {
                return; // An unsupported skin must not interrupt the rest of PLAYER_LIST.
            }
            final int total = body.readableBytes();
            while (body.isReadable()) {
                final PacketWrapper packet = PacketWrapper.create(ClientboundPackets26_4.CUSTOM_PAYLOAD, user);
                packet.write(Types.STRING, CHANNEL);
                packet.write(Types.UUID, playerUuid);
                packet.write(Types.INT, total);
                packet.write(Types.INT, body.readerIndex());
                final byte[] chunk = new byte[Math.min(body.readableBytes(), CHUNK)];
                body.readBytes(chunk);
                packet.write(Types.REMAINING_BYTES, chunk);
                packet.send(BedrockProtocol.class);
            }
        } finally {
            body.release();
        }
    }

    static void encode(final ByteBuf body, final SkinData skin) {
        body.writeBoolean("slim".equalsIgnoreCase(skin.armSize()));
        body.writeBoolean(skin.persona() || !skin.personaPieces().isEmpty());
        body.writeBoolean(skin.premium());
        string(body, skin.skinResourcePatch(), 65536);
        string(body, skin.geometryData(), 1048576);
        image(body, skin.skinData());
        image(body, skin.capeData());
        if (skin.animations().size() > 16) throw new IllegalArgumentException("Too many skin animations");
        body.writeByte(skin.animations().size());
        for (SkinData.AnimationData animation : skin.animations()) {
            body.writeInt(animation.type()).writeFloat(animation.frames()).writeInt(animation.expression());
            image(body, animation.image());
        }
    }

    private static void string(final ByteBuf body, final String text, final int limit) {
        if (text.length() > limit) throw new IllegalArgumentException("Skin metadata too large");
        final byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > limit) throw new IllegalArgumentException("Skin metadata too large");
        body.writeInt(bytes.length).writeBytes(bytes);
    }

    private static void image(final ByteBuf body, final BufferedImage image) {
        if (image != null && (image.getWidth() > 2048 || image.getHeight() > 2048
                || (long) image.getWidth() * image.getHeight() * 4 > body.maxWritableBytes())) {
            throw new IllegalArgumentException("Skin image too large");
        }
        IMAGE.write(body, image);
    }
}
