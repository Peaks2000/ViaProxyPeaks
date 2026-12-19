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

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.raphimc.viabedrock.protocol.model.SkinData;
import net.raphimc.viabedrock.protocol.types.primitive.ImageType;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class ViaProxySkinProviderTest {

    @Test
    void serializesOnlyRenderFieldsUsingByteLengths() {
        final ByteBuf body = Unpooled.buffer(256, ViaProxySkinProvider.MAX_BYTES);
        try {
            final String geometry = "雪".repeat(240000);
            ViaProxySkinProvider.encode(body, skin(geometry));
            assertTrue(body.readBoolean());
            assertTrue(body.readBoolean());
            assertFalse(body.readBoolean());
            assertEquals("patch", body.readCharSequence(body.readInt(), StandardCharsets.UTF_8).toString());
            assertEquals(geometry, body.readCharSequence(body.readInt(), StandardCharsets.UTF_8).toString());
            final ImageType images = new ImageType(2048);
            assertEquals(0xFFEE9988, images.read(body).getRGB(1, 0));
            assertNull(images.read(body));
            assertEquals(1, body.readUnsignedByte());
            assertEquals(3, body.readInt());
            assertEquals(2F, body.readFloat());
            assertEquals(0, body.readInt());
            assertEquals(0xFFEE9988, images.read(body).getRGB(1, 0));
            assertFalse(body.isReadable());
        } finally {
            body.release();
        }
    }

    @Test
    void rejectsOversizedMetadataBeforeSendingAnyFragment() {
        final ByteBuf body = Unpooled.buffer(256, ViaProxySkinProvider.MAX_BYTES);
        try {
            assertThrows(IllegalArgumentException.class, () -> ViaProxySkinProvider.encode(body, skin("雪".repeat(400000))));
        } finally {
            body.release();
        }
    }

    private static SkinData skin(String geometry) {
        final BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(1, 0, 0xFFEE9988);
        return new SkinData("excluded", "patch", image, List.of(new SkinData.AnimationData(image, 3, 2F, 0)),
                null, geometry, "excluded", "excluded", false, true, false, false, "excluded", "excluded",
                "Slim", "", List.of(), List.of(), false);
    }
}
