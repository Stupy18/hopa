package ro.hopa.gateway;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.LocalDate;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Component;

/**
 * Hides who drove where. The detector must tell cars apart, but nobody needs to know whose they are,
 * so a driver gets a name that cannot be traced back and that is different tomorrow.
 */
@Component
public class Pseudonyms {
    private final SecretKey key;

    public Pseudonyms(SecretKey jwtKey) {
        this.key = jwtKey;
    }

    String today(String username) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            byte[] hash = mac.doFinal((LocalDate.now() + "|" + username).getBytes(StandardCharsets.UTF_8));
            return "driver-" + HexFormat.of().formatHex(hash, 0, 8);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
