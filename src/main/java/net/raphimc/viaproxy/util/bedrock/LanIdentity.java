package net.raphimc.viaproxy.util.bedrock;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import net.raphimc.viabedrock.api.util.CryptUtil;
import net.raphimc.viabedrock.api.util.Fnv1;
import net.raphimc.viabedrock.protocol.storage.AuthData;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class LanIdentity {

    public static AuthData create(final String nonce) {
        // NetherNet negotiates before the Java client sends its login name.
        final String name = "ViaPeaks" + Integer.toHexString(ThreadLocalRandom.current().nextInt());
        final long id = Fnv1.fnv1_64(name.getBytes(StandardCharsets.UTF_8));
        final String xuid = Long.toUnsignedString(id);
        final UUID identity = UUID.nameUUIDFromBytes(("pocket-auth-1-xuid:" + xuid).getBytes(StandardCharsets.UTF_8));
        final KeyPair keys = CryptUtil.generateEcdsa384KeyPair();
        final String key = Base64.getEncoder().encodeToString(keys.getPublic().getEncoded());
        final Instant now = Instant.now();
        final String token = Jwts.builder()
                .signWith(keys.getPrivate(), Jwts.SIG.ES384)
                .header().add("x5u", key).and()
                .claim(Claims.AUDIENCE, "api://auth-minecraft-services/multiplayer")
                .claim("cpk", key).claim("leguuid", identity)
                .claim("mid", Long.toHexString(id).toUpperCase(Locale.ROOT))
                .claim("nid", "").claim("nname", "").claim("pid", "").claim("pname", "")
                .claim("xid", xuid).claim("xname", name)
                .issuedAt(Date.from(now)).expiration(Date.from(now.plus(1, ChronoUnit.DAYS)))
                .compact();
        final AuthData auth = new AuthData(token, keys);
        auth.setSelfSignedId(identity);
        auth.setClientRandomId(Fnv1.fnv1_64(identity.toString().getBytes(StandardCharsets.UTF_8)));
        auth.setClientHostedNonce(nonce);
        return auth;
    }

    private LanIdentity() {
    }

}
