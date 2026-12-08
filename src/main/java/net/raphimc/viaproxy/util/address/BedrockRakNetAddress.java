package net.raphimc.viaproxy.util.address;

import java.net.InetSocketAddress;

public final class BedrockRakNetAddress extends InetSocketAddress implements BedrockWorldAddress {

    private final String nonce;

    public BedrockRakNetAddress(final String host, final int port, final String nonce) {
        super(host, port);
        this.nonce = nonce;
    }

    @Override
    public String nonce() {
        return this.nonce;
    }

}
