package cl.streambox.tv;

import org.json.JSONException;
import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;

/**
 * Cifra el informe de señales antes de subirlo (2026-12-13, pedido del usuario: «Haz que la info
 * vaya encriptada»). El repo de Lista M3U es público: el informe va con una llave AES-256 al azar
 * (AES-GCM, IV de 12 bytes) envuelta con RSA-OAEP SHA-256 usando la llave pública de abajo (la
 * misma de {@code lista-m3u/data/tv-reports-public.pem}). Solo los workflows de Lista M3U, con la
 * llave privada en un secreto, pueden leerlo ({@code scripts/tv_crypto.py}).
 */
final class TvReportCrypto {
    static final String ALG = "RSA-OAEP-256+A256GCM";
    /** Llave pública RSA 3072 (X.509, DER en Base64). No es secreta. */
    static final String PUBLIC_KEY =
            "MIIBojANBgkqhkiG9w0BAQEFAAOCAY8AMIIBigKCAYEAomgBm8zd1qHwCSAB+7A/r2tLvuKlnv/sMy9csHYuYb69Q4"
            + "n5oBBTJEwBFamQ0ipiAP2h2/r0NAtLepJ6jbCup4LWu2I2PI5v2Uz/Cf6Gpdk4BnZQjrEh0vYAxa6YcEr3KE8Ous0b"
            + "AkaQ7pZXlLIbXuXQUDU4BeioC/LOj5dMQrnU/PY+CPaFrcfZMVzH9K9hnXRNOLKinjx2R5FZSTsSDdm0SbUDHZ4NHX"
            + "5GBJgqhkwu7IG/+DqTB+o+7HjyNKOYSFsFB3A8zqlLv3j8oQTmuvGG/79ofAaIubwq3skThV4pb+aa61ZBYsPZOSSY"
            + "gOZSBbozsJnDcz8rF41ZHR6taaJgoEi69IJOQg3cKs2w4jzxelMg7w7RcnGnyXQQwa9oHygRCoHrVdj2XtScrjzLE9"
            + "Z/Fg0LbbNgZlxwhRl3iaqZUrHwMBz3p/3Q3oNTMl0r0SJMDtjX7iZVQXr3StyDbbuj9F77a5QW2WyjTNRRazSDifIA"
            + "OZVp7V4pC+nhF10fAgMBAAE=";

    private TvReportCrypto() {
    }

    static String encrypt(String plainText) throws GeneralSecurityException, JSONException {
        return encrypt(plainText, publicKey(PUBLIC_KEY));
    }

    static String encrypt(String plainText, PublicKey publicKey) throws GeneralSecurityException, JSONException {
        KeyGenerator generator = KeyGenerator.getInstance("AES");
        generator.init(256);
        SecretKey key = generator.generateKey();
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);
        Cipher aes = Cipher.getInstance("AES/GCM/NoPadding");
        aes.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
        byte[] data = aes.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
        Cipher rsa = Cipher.getInstance("RSA/ECB/OAEPPadding");
        rsa.init(Cipher.ENCRYPT_MODE, publicKey, oaep());
        byte[] wrapped = rsa.doFinal(key.getEncoded());
        Base64.Encoder base64 = Base64.getEncoder();
        return new JSONObject()
                .put("v", 1)
                .put("alg", ALG)
                .put("key", base64.encodeToString(wrapped))
                .put("iv", base64.encodeToString(iv))
                .put("data", base64.encodeToString(data))
                .toString() + "\n";
    }

    static OAEPParameterSpec oaep() {
        return new OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT);
    }

    static PublicKey publicKey(String base64Der) throws GeneralSecurityException {
        return KeyFactory.getInstance("RSA")
                .generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(base64Der)));
    }
}
