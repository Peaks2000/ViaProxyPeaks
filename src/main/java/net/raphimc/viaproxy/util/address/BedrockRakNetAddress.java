package net.raphimc.viaproxy.util.address;

import java.net.InetSocketAddress;

public final class BedrockRakNetAddress extends InetSocketAddress implements BedrockWorldAddress {

    private final String nonce;

    public BedrockRakNetAddress(final String host, final int port, final String nonce) {
        super(host, port);
        this.nonce = nonce;
    }

    public BedrockRakNetAddress(final InetSocketAddress resolved) {
        super(java.util.Objects.requireNonNull(resolved.getAddress()), resolved.getPort());
        this.nonce = null;
    }

    @Override
    public String nonce() {
        return this.nonce;
    }

}
