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
package net.raphimc.viaproxy.util.address;

public class NetherNetXboxJsonRpcAddress extends org.cloudburstmc.netty.channel.nethernet.config.NetherNetAddress implements NetherNetAddress, BedrockWorldAddress {

    private final String nonce;
    private final String signalingId;

    public NetherNetXboxJsonRpcAddress(final String networkId) {
        this(networkId, null, null);
    }

    public NetherNetXboxJsonRpcAddress(final String networkId, final String nonce, final String signalingId) {
        super(networkId);
        this.nonce = nonce;
        this.signalingId = signalingId;
    }

    public String signalingId() {
        return this.signalingId;
    }

    @Override
    public String nonce() {
        return this.nonce;
    }

}
