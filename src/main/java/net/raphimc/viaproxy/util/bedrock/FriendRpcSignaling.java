package net.raphimc.viaproxy.util.bedrock;

import org.cloudburstmc.netty.channel.nethernet.signaling.NetherNetXboxRpcSignaling;

public final class FriendRpcSignaling extends NetherNetXboxRpcSignaling {

    private final String messagingId;

    public FriendRpcSignaling(final String authorization, final String messagingId) {
        super(authorization);
        this.messagingId = messagingId;
    }

    @Override
    public void sendSignal(final String target, final String signal) {
        super.sendSignal(this.messagingId, signal);
    }

}
