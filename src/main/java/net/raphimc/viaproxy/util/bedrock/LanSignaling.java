/*
 * This file is part of ViaFabricPlus - https://github.com/ViaVersion/ViaFabricPlus
 * Copyright (C) 2021-2026 the original authors
 *                         - Florian Reuth <git@florianreuth.de>
 *                         - RK_01/RaphiMC
 * Copyright (C) 2023-2026 ViaVersion and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package net.raphimc.viaproxy.util.bedrock;

import net.raphimc.viaproxy.util.logging.Logger;
import net.raphimc.viabedrock.netty.nethernet.LanConnectResponse;
import org.cloudburstmc.netty.channel.nethernet.NetherNetConstants;
import org.cloudburstmc.netty.channel.nethernet.signaling.IceServerInfo;
import org.cloudburstmc.netty.channel.nethernet.signaling.NetherNetClientSignaling;
import org.cloudburstmc.netty.channel.nethernet.signaling.NetherNetDiscovery;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.FixedRecvByteBufAllocator;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.socket.DatagramPacket;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import org.cloudburstmc.netty.channel.nethernet.signaling.NetherNetSignaling;

/**
 * Makes LAN signaling tolerant of incomplete ICE candidates emitted by some
 * Bedrock hosts. A bad candidate must not invalidate the entire SDP answer;
 * valid candidates are also delivered separately through CANDIDATEADD.
 */
public final class LanSignaling implements NetherNetClientSignaling {

    private static final String CONNECT_RESPONSE = "CONNECTRESPONSE ";
    private static final String CANDIDATE_ADD = "CANDIDATEADD ";

    private final long localId = ThreadLocalRandom.current().nextLong();
    private final Discovery discovery = new Discovery(this.localId);
    private volatile InetSocketAddress remote;
    private volatile long remoteId;

    @Override
    public CompletableFuture<List<IceServerInfo>> connect(final SocketAddress address) {
        if (!(address instanceof InetSocketAddress target)) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("LAN signaling requires an IP address"));
        }
        final CompletableFuture<List<IceServerInfo>> connected = new CompletableFuture<>();
        this.remote = target;
        try {
            this.discovery.bind(new InetSocketAddress(0));
            this.discovery.sendDiscoveryRequest(target, (id, data) -> {
                try {
                    if (target.equals(this.discovery.sender())) {
                        this.remoteId = id;
                        this.discovery.setSignalPeer(target, id);
                        connected.complete(Collections.emptyList());
                    }
                } finally {
                    data.release();
                }
            });
        } catch (RuntimeException e) {
            connected.completeExceptionally(e);
        }
        return connected;
    }

    @Override
    public void sendSignal(final String target, final String message) {
        final long id = target == null || target.equals("0") ? this.remoteId : Long.parseUnsignedLong(target);
        this.discovery.sendSignal(this.remote, id, message);
    }

    @Override
    public void setSignalHandler(final String connectionId, final NetherNetSignaling.SignalHandler handler) {
        final AtomicBoolean answerReceived = new AtomicBoolean();
        this.discovery.registerSignalHandler(connectionId, signal -> {
            if (!java.util.Objects.equals(this.remote, this.discovery.sender())) return;
            if (signal != null && signal.startsWith(CONNECT_RESPONSE) && !answerReceived.compareAndSet(false, true)) {
                return;
            }
            final String sanitized = sanitizeSignal(signal);
            if (sanitized != null) {
                handler.onSignal(sanitized);
            }
        });
    }

    @Override
    public void removeSignalHandler(final String connectionId) {
        this.discovery.unregisterSignalHandler(connectionId);
    }

    @Override
    public void setFailureHandler(final FailureHandler handler) {
        // The NetherNet channel enforces the connection timeout.
    }

    @Override
    public String getLocalNetworkId() {
        return Long.toUnsignedString(this.localId);
    }

    @Override
    public boolean isActive() {
        return this.discovery.isActive();
    }

    @Override
    public void close() {
        this.discovery.close();
    }

    static final class Discovery extends NetherNetDiscovery {
        private static final int DISCOVERY_HEADER_LENGTH = Short.BYTES + 2 * Long.BYTES;
        private final long localId;
        private final ThreadLocal<InetSocketAddress> sender = new ThreadLocal<>();
        private volatile EventLoopGroup eventLoops;
        private volatile SignalPeer signalPeer;

        Discovery(final long id) {
            super(id);
            this.localId = id;
        }

        void setSignalPeer(final InetSocketAddress address, final long id) {
            this.signalPeer = new SignalPeer(address, id);
        }

        InetSocketAddress sender() {
            return this.sender.get();
        }

        @Override
        public void channelRegistered(final ChannelHandlerContext context) throws Exception {
            this.eventLoops = context.channel().eventLoop().parent();
            context.channel().config().setRecvByteBufAllocator(new FixedRecvByteBufAllocator(65_535));
            super.channelRegistered(context);
        }

        @Override
        public void close() {
            super.close();
            if (this.eventLoops != null) {
                this.eventLoops.shutdownGracefully();
            }
        }

        @Override
        protected void channelRead0(final ChannelHandlerContext context, final DatagramPacket packet) throws Exception {
            this.sender.set(packet.sender());
            final DatagramPacket repaired = repair(packet);
            try {
                super.channelRead0(context, repaired);
            } finally {
                if (repaired != packet) {
                    repaired.release();
                }
                this.sender.remove();
            }
        }

        private DatagramPacket repair(final DatagramPacket packet) {
            ByteBuf decoded = null;
            final ByteBuf encrypted = packet.content().retainedDuplicate();
            try {
                decoded = NetherNetConstants.decryptDiscoveryPacket(encrypted);
                if (decoded == null || decoded.readableBytes() < DISCOVERY_HEADER_LENGTH) {
                    return packet;
                }
                final SignalPeer peer = this.signalPeer;
                final LanConnectResponse response = peer != null && peer.address().equals(packet.sender())
                        ? LanConnectResponse.read(decoded, this.localId) : null;
                if (response != null && response.senderId() == peer.id()) {
                    final ByteBuf message = response.toDiscoveryMessage(decoded, this.localId);
                    try {
                        return packet.replace(Unpooled.wrappedBuffer(NetherNetConstants.encryptDiscoveryPacket(message)));
                    } finally {
                        message.release();
                    }
                }
                if (decoded.getUnsignedShortLE(decoded.readerIndex()) != NetherNetConstants.ID_DISCOVERY_MESSAGE
                        || NetherNetDiscoveryPacketFixer.repairTruncatedConnectResponseLength(
                                decoded.slice(decoded.readerIndex() + DISCOVERY_HEADER_LENGTH,
                                        decoded.readableBytes() - DISCOVERY_HEADER_LENGTH)) == 0) {
                    return packet;
                }
                return packet.replace(Unpooled.wrappedBuffer(NetherNetConstants.encryptDiscoveryPacket(decoded)));
            } catch (Exception ignored) {
                return packet;
            } finally {
                if (decoded != null) {
                    decoded.release();
                }
                encrypted.release();
            }
        }

        private record SignalPeer(InetSocketAddress address, long id) {
        }
    }

    static String sanitizeSignal(final String signal) {
        if (signal == null) {
            return signal;
        }
        if (signal.startsWith(CANDIDATE_ADD)) {
            final String[] parts = signal.split(" ", 3);
            if (parts.length < 3 || !isSupportedCandidate(parts[2])) {
                Logger.LOGGER.warn("Ignored an unsupported NetherNet LAN ICE candidate");
                return null;
            }
            Logger.LOGGER.info("Accepted a private IPv4 NetherNet LAN ICE candidate");
            return signal;
        }
        if (!signal.startsWith(CONNECT_RESPONSE)) {
            return signal;
        }

        final StringBuilder validSignal = new StringBuilder(signal.length());
        int removedCandidates = 0;
        int retainedCandidates = 0;
        int lineStart = 0;
        while (lineStart < signal.length()) {
            final int newline = signal.indexOf('\n', lineStart);
            final int nextLine = newline == -1 ? signal.length() : newline + 1;
            if (signal.startsWith("a=candidate:", lineStart)
                && !isSupportedCandidate(signal.substring(lineStart, nextLine))) {
                removedCandidates++;
            } else {
                if (signal.startsWith("a=candidate:", lineStart)) {
                    retainedCandidates++;
                }
                validSignal.append(signal, lineStart, nextLine);
            }
            lineStart = nextLine;
        }
        if (removedCandidates > 0) {
            Logger.LOGGER.warn("Removed {} unsupported ICE candidate(s) from the NetherNet LAN SDP answer", removedCandidates);
        }
        if (retainedCandidates > 0) {
            Logger.LOGGER.info("Accepted {} private IPv4 ICE candidate(s) from the NetherNet LAN SDP answer", retainedCandidates);
        }
        if (retainedCandidates == 0) {
            Logger.LOGGER.warn("The NetherNet LAN SDP answer contained no usable private IPv4 ICE candidate");
        }
        return validSignal.toString();
    }

    private static boolean isSupportedCandidate(final String line) {
        final String[] fields = line.trim().split("\\s+");
        if (fields.length < 8 || !"typ".equals(fields[6]) || !isLanIpv4Address(fields[4])) {
            return false;
        }
        try {
            final int port = Integer.parseInt(fields[5]);
            return port > 0 && port <= 65_535;
        } catch (final NumberFormatException ignored) {
            return false;
        }
    }

    private static boolean isLanIpv4Address(final String address) {
        final String[] octets = address.split("\\.", -1);
        if (octets.length != 4) {
            return false;
        }
        final int[] values = new int[4];
        try {
            for (int i = 0; i < octets.length; i++) {
                values[i] = Integer.parseInt(octets[i]);
                if (values[i] < 0 || values[i] > 255) {
                    return false;
                }
            }
        } catch (final NumberFormatException ignored) {
            return false;
        }
        return values[0] == 10
            || values[0] == 172 && values[1] >= 16 && values[1] <= 31
            || values[0] == 192 && values[1] == 168
            || values[0] == 169 && values[1] == 254;
    }

}
