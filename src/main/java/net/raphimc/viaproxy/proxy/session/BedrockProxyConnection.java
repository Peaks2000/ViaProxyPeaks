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
package net.raphimc.viaproxy.proxy.session;

import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.socket.nio.NioDatagramChannel;
import net.raphimc.viabedrock.protocol.data.ProtocolConstants;
import net.raphimc.viabedrock.protocol.storage.AuthData;
import net.raphimc.viaproxy.util.address.BedrockRakNetAddress;
import net.raphimc.viaproxy.util.address.BedrockWorldAddress;
import net.raphimc.viaproxy.util.bedrock.LanIdentity;
import net.raphimc.viaproxy.util.bedrock.LanSignaling;
import net.raphimc.viaproxy.util.bedrock.FriendRpcSignaling;
import org.cloudburstmc.netty.channel.raknet.RakChannelFactory;
import org.cloudburstmc.netty.channel.raknet.config.RakChannelOption;
import net.raphimc.minecraftauth.bedrock.BedrockAuthManager;
import net.raphimc.minecraftauth.bedrock.model.MinecraftMultiplayerToken;
import net.raphimc.netminecraft.util.EventLoops;
import net.raphimc.netminecraft.util.TransportType;
import net.raphimc.viaproxy.ViaProxy;
import net.raphimc.viaproxy.saves.impl.accounts.BedrockAccount;
import net.raphimc.viaproxy.util.address.NetherNetLanAddress;
import net.raphimc.viaproxy.util.address.NetherNetXboxAddress;
import net.raphimc.viaproxy.util.address.NetherNetXboxJsonRpcAddress;
import dev.kastle.netty.channel.nethernet.NetherNetChannelFactory;
import dev.kastle.netty.channel.nethernet.config.NetherChannelOption;
import dev.kastle.netty.channel.nethernet.signaling.*;
import net.raphimc.viaproxy.util.bedrock.BedrockNetherNetIdentity;
import net.raphimc.viaproxy.util.bedrock.BedrockNetherNetIdentitySignaling;
import net.raphimc.viaproxy.util.bedrock.BedrockHttpSignaling;
import net.raphimc.viabedrock.netty.nethernet.NetworkSettingsHandshake;
import net.raphimc.viaproxy.util.bedrock.WebRtcNativeLibrary;

import java.net.SocketAddress;
import java.net.InetSocketAddress;

public class BedrockProxyConnection extends ProxyConnection {

    private AuthData netherNetAuth;
    private boolean automatic;
    private NetworkSettingsHandshake negotiation;

    public void enableTransportFallback() {
        this.automatic = true;
    }

    public boolean isRetrying() {
        return this.negotiation != null && this.negotiation.closedEarly();
    }

    public BedrockProxyConnection(final ChannelInitializer<Channel> channelInitializer, final Channel c2p) {
        super(channelInitializer, c2p);
    }

    @Override
    public void initialize(final TransportType transportType, final Bootstrap bootstrap) {
        final SocketAddress serverAddress = this.getServerAddress();
        final int timeout = ViaProxy.getConfig().getBackend().getConnectTimeout();
        bootstrap.group(EventLoops.getClientEventLoop(TransportType.NIO))
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, timeout)
                .attr(ProxyConnection.PROXY_CONNECTION_ATTRIBUTE_KEY, this)
                .handler(this.channelInitializer);
        if (serverAddress instanceof BedrockRakNetAddress) {
            bootstrap.channelFactory(RakChannelFactory.client(NioDatagramChannel.class))
                    .option(RakChannelOption.RAK_PROTOCOL_VERSION, ProtocolConstants.BEDROCK_RAKNET_PROTOCOL_VERSION)
                    .option(RakChannelOption.RAK_CONNECT_TIMEOUT, (long) timeout);
            this.channelFuture = bootstrap.register().syncUninterruptibly();
            return;
        }

        final NetherNetClientSignaling netherNetSignaling;
        if (serverAddress instanceof NetherNetLanAddress) {
            netherNetSignaling = new LanSignaling();
        } else if (serverAddress instanceof NetherNetXboxAddress || serverAddress instanceof NetherNetXboxJsonRpcAddress) {
            if (this.getUserOptions().account() instanceof BedrockAccount bedrockAccount) {
                if (serverAddress instanceof NetherNetXboxAddress) {
                    netherNetSignaling = new NetherNetXboxSignaling(bedrockAccount.getAuthManager().getMinecraftSession().getUpToDateUnchecked().getAuthorizationHeader());
                } else if (serverAddress instanceof NetherNetXboxJsonRpcAddress rpc) {
                    final String authorization = bedrockAccount.getAuthManager().getMinecraftSession().getUpToDateUnchecked().getAuthorizationHeader();
                    netherNetSignaling = rpc.signalingId() == null ? new NetherNetXboxRpcSignaling(authorization)
                            : new FriendRpcSignaling(authorization, rpc.signalingId());
                } else {
                    throw new IllegalStateException("Unsupported NetherNet address type: " + serverAddress.getClass().getName());
                }
            } else {
                this.kickClient("§cThe configured target server requires Xbox signaling, but no Minecraft: Bedrock Edition account is selected.");
                return;
            }
        } else {
            netherNetSignaling = null;
        }

        final BedrockNetherNetIdentity identity;
        if (serverAddress instanceof NetherNetLanAddress lan) {
            identity = BedrockNetherNetIdentity.selfSigned(LanIdentity.create(lan.nonce()));
        } else if (this.getUserOptions().account() instanceof BedrockAccount bedrockAccount) {
            final BedrockAuthManager authManager = bedrockAccount.getAuthManager();
            final MinecraftMultiplayerToken multiplayerToken = authManager.getMinecraftMultiplayerToken().getUpToDateUnchecked();
            identity = BedrockNetherNetIdentity.createAuthenticated(multiplayerToken, authManager.getSessionKeyPair(), authManager.getDeviceId());
        } else if (serverAddress instanceof InetSocketAddress) {
            identity = BedrockNetherNetIdentity.selfSigned(LanIdentity.create(null));
        } else {
            throw new IllegalArgumentException("Missing Bedrock identity");
        }

        // Keep the same credentials through signaling and login even if the account refreshes.
        this.netherNetAuth = identity.authData();
        if (serverAddress instanceof BedrockWorldAddress target) {
            this.netherNetAuth.setClientHostedNonce(target.nonce());
        }
        if (netherNetSignaling == null) {
            final BedrockHttpSignaling http = new BedrockHttpSignaling((InetSocketAddress) serverAddress, identity);
            bootstrap.channelFactory(() -> {
                final var channel = http.newChannel();
                if (this.automatic) {
                    this.negotiation = new NetworkSettingsHandshake();
                    channel.pipeline().addLast(this.negotiation);
                }
                return channel;
            });
        } else {
            final var signaling = new BedrockNetherNetIdentitySignaling(netherNetSignaling, identity);
            final var factory = NetherNetChannelFactory.client(WebRtcNativeLibrary.factory(), signaling);
            bootstrap.channelFactory(() -> {
                final var channel = factory.newChannel();
                channel.config().getOption(NetherChannelOption.NETHER_PORT_ALLOCATOR_CONFIG).setDisableCostlyNetworks(false);
                return channel;
            });
        }
        bootstrap.option(NetherChannelOption.NETHER_CLIENT_HANDSHAKE_TIMEOUT_MS, timeout)
                .option(NetherChannelOption.NETHER_CLIENT_MAX_HANDSHAKE_ATTEMPTS, 0);
        this.channelFuture = bootstrap.register().syncUninterruptibly();
    }

    public AuthData getLanAuth() {
        return this.netherNetAuth;
    }

}
