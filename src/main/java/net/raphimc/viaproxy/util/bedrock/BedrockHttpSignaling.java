/*
 * This file is part of ViaFabricPlus - https://github.com/ViaVersion/ViaFabricPlus
 * Copyright (C) 2021-2026 the original authors
 * Copyright (C) 2023-2026 ViaVersion and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package net.raphimc.viaproxy.util.bedrock;

import dev.kastle.netty.channel.nethernet.NetherNetClientChannel;
import dev.kastle.netty.channel.nethernet.NetherNetConstants;
import dev.kastle.netty.channel.nethernet.signaling.NetherNetClientSignaling;
import dev.kastle.webrtc.PeerConnectionFactory;
import dev.kastle.webrtc.RTCIceGatheringState;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import net.raphimc.viaproxy.util.address.BedrockHttpAddress;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLHandshakeException;
import java.util.concurrent.CompletionException;

/** The dedicated-server HTTP handshake carries a complete, non-trickled WebRTC offer. */
public final class BedrockHttpSignaling implements NetherNetClientSignaling {

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final InetSocketAddress server;
    private URI endpoint;
    private final BedrockNetherNetIdentity identity;
    private final String networkId = Long.toUnsignedString(UUID.randomUUID().getLeastSignificantBits());
    private volatile SignalHandler handler;
    private volatile boolean closed;
    private HttpChannel channel;
    private long connectionId;
    private boolean offerPending;

    public BedrockHttpSignaling(final InetSocketAddress server, final BedrockNetherNetIdentity identity) {
        this.server = server;
        this.identity = identity;
    }

    static URI endpoint(final InetSocketAddress server, final boolean secure) {
        try {
            return new URI(secure ? "https" : "http", null, server.getHostString(), server.getPort(), "/v1/join", null, null);
        } catch (java.net.URISyntaxException e) {
            throw new IllegalArgumentException("Invalid Bedrock server address", e);
        }
    }

    public NetherNetClientChannel newChannel() {
        this.channel = new HttpChannel(WebRtcNativeLibrary.factory(), this);
        this.channel.setTargetNetworkId("0");
        return this.channel;
    }

    @Override
    public CompletableFuture<List<IceServerInfo>> connect(final SocketAddress address) {
        if (server instanceof BedrockHttpAddress explicit) {
            endpoint = endpoint(server, explicit.secure());
            return CompletableFuture.completedFuture(List.of());
        }
        // Detect plain HTTP using a credential-free request. Never downgrade a certificate error.
        final URI secure = endpoint(server, true);
        final HttpRequest probe = HttpRequest.newBuilder(secure).timeout(Duration.ofSeconds(3)).GET().build();
        return HTTP.sendAsync(probe, HttpResponse.BodyHandlers.discarding()).handle((response, error) -> {
            Throwable cause = error;
            while (cause instanceof CompletionException) cause = cause.getCause();
            if (cause == null) {
                endpoint = secure;
            } else if (canProbePlain(server, identity.authData().getSelfSignedId() != null, cause)) {
                endpoint = endpoint(server, false);
            } else {
                throw new CompletionException(cause);
            }
            return List.of();
        });
    }

    static boolean canProbePlain(final InetSocketAddress server, final boolean selfSigned, final Throwable cause) {
        // BDS on a LAN can reject a TLS probe with a fatal handshake alert.
        // Require an explicit http:// address for public hosts and Xbox identities.
        if (!selfSigned || server.isUnresolved() || !(cause instanceof SSLException)) return false;
        if (!server.getAddress().isSiteLocalAddress() && !server.getAddress().isLoopbackAddress()) return false;
        if (cause instanceof SSLHandshakeException) {
            return cause.getCause() == null && cause.getMessage() != null
                    && cause.getMessage().endsWith("Received fatal alert: handshake_failure");
        }
        return cause.getMessage() != null && cause.getMessage().contains("Unrecognized SSL message");
    }

    @Override
    public void sendSignal(final String targetNetworkId, final String signal) {
        if (this.closed || !signal.startsWith("CONNECTREQUEST ") || this.offerPending) {
            return;
        }
        this.connectionId = Long.parseUnsignedLong(signal.split(" ", 3)[1]);
        this.offerPending = true;
        this.channel.eventLoop().execute(this::sendGatheredOffer);
    }

    private void sendGatheredOffer() {
        if (this.closed || !this.channel.isOpen()) {
            return;
        }
        final String offer = this.channel.gatheredOffer();
        if (offer == null) {
            this.channel.eventLoop().schedule(this::sendGatheredOffer, 50, TimeUnit.MILLISECONDS);
            return;
        }
        final URI join = URI.create(this.endpoint.toString() + "/" + this.networkId);
        final HttpRequest request = HttpRequest.newBuilder(join).timeout(Duration.ofSeconds(10))
            .header("Content-Type", "application/sdp").header("Accept", "application/sdp")
            .POST(HttpRequest.BodyPublishers.ofString(this.identity.augmentOffer(offer))).build();
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString()).whenComplete((response, failure) ->
            this.channel.eventLoop().execute(() -> {
                if (this.closed) {
                    return;
                }
                if (failure != null || response.statusCode() / 100 != 2 || !response.body().startsWith("v=")) {
                    final String reason = failure != null ? "NetherNet HTTP signaling failed: " + failure.getClass().getSimpleName()
                        : "NetherNet HTTP signaling returned HTTP " + response.statusCode() + " without a usable SDP answer";
                    this.channel.failHandshake(new ConnectException(reason));
                } else if (this.handler != null) {
                    this.handler.onSignal(NetherNetConstants.buildSignalConnectResponse(this.connectionId, response.body()));
                }
            }));
    }

    @Override
    public void setNotFoundHandler(final NotFoundHandler handler) {
    }

    @Override
    public void setSignalHandler(final long connectionId, final SignalHandler handler) {
        this.handler = handler;
    }

    @Override
    public void removeSignalHandler(final long connectionId) {
        this.handler = null;
    }

    @Override
    public String getLocalNetworkId() {
        return this.networkId;
    }

    @Override
    public void close() {
        this.closed = true;
        this.handler = null;
    }

    private static final class HttpChannel extends NetherNetClientChannel {
        private ChannelPromise pendingConnect;

        HttpChannel(final PeerConnectionFactory factory, final NetherNetClientSignaling signaling) {
            super(factory, signaling);
            // Closing the channel alone reports a blank ClosedChannelException to the join screen.
            pipeline().addLast(new ChannelOutboundHandlerAdapter() {
                @Override
                public void connect(final ChannelHandlerContext ctx, final SocketAddress remote, final SocketAddress local,
                                    final ChannelPromise promise) {
                    pendingConnect = promise;
                    promise.addListener(ignored -> pendingConnect = null);
                    ctx.pipeline().remove(this);
                    ctx.connect(remote, local, promise);
                }
            });
        }

        void failHandshake(final ConnectException reason) {
            if (this.pendingConnect != null) this.pendingConnect.tryFailure(reason);
            close();
        }

        String gatheredOffer() {
            return this.peerConnection != null && this.peerConnection.getIceGatheringState() == RTCIceGatheringState.COMPLETE
                ? this.peerConnection.getLocalDescription().sdp : null;
        }
    }
}
