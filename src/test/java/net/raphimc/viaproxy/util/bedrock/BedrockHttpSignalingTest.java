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
package net.raphimc.viaproxy.util.bedrock;

import org.junit.jupiter.api.Test;

import javax.net.ssl.SSLException;
import javax.net.ssl.SSLHandshakeException;
import java.net.InetSocketAddress;
import java.security.cert.CertificateException;

import static org.junit.jupiter.api.Assertions.*;

final class BedrockHttpSignalingTest {
    private static final InetSocketAddress LAN = new InetSocketAddress("192.168.1.2", 19132);

    @Test
    void plainFallbackRequiresLocalServerAndSelfSignedIdentity() {
        final SSLException plain = new SSLException("Unrecognized SSL message, plaintext connection?");
        assertTrue(BedrockHttpSignaling.canProbePlain(LAN, true, plain));
        assertFalse(BedrockHttpSignaling.canProbePlain(LAN, false, plain));
        assertFalse(BedrockHttpSignaling.canProbePlain(new InetSocketAddress("192.0.2.7", 19132), true, plain));
        assertFalse(BedrockHttpSignaling.canProbePlain(InetSocketAddress.createUnresolved("server", 19132), true, plain));
    }

    @Test
    void acceptsBdsAlertButNeverCertificateFailure() {
        final SSLHandshakeException alert = new SSLHandshakeException("Received fatal alert: handshake_failure");
        assertTrue(BedrockHttpSignaling.canProbePlain(LAN, true, alert));
        assertFalse(BedrockHttpSignaling.canProbePlain(LAN, false, alert));
        alert.initCause(new CertificateException());
        assertFalse(BedrockHttpSignaling.canProbePlain(LAN, true, alert));
        assertFalse(BedrockHttpSignaling.canProbePlain(LAN, true, new SSLHandshakeException("PKIX path building failed")));
    }
}
