package in.dishdash.common.crypto;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** AES-256-GCM. Output: base64(iv[12] | tag[16] | ciphertext), the format the previous server wrote, so data carries over. */
public final class Encryptor {
    private static final int IV = 12;
    private static final int TAG = 16;
    /** Public, so worthless as protection: for laptops and tests only. */
    private static final String DEV_KEY =
            Base64.getEncoder().encodeToString("dishdash-development-only-key-32".getBytes(StandardCharsets.UTF_8));

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public Encryptor(String base64Key) {
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(base64Key == null ? "" : base64Key.trim());
        } catch (IllegalArgumentException e) {
            raw = new byte[0];
        }
        if (raw.length != 32)
            throw new IllegalStateException("DATA_ENCRYPTION_KEY must be 32 bytes, base64 encoded");
        this.key = new SecretKeySpec(raw, "AES");
    }

    /** {@code key} is DATA_ENCRYPTION_KEY. Services that share data must share it; production refuses to start without it. */
    public static Encryptor fromSetting(String key, boolean production) {
        boolean missing = key == null || key.isBlank();
        if (production && missing) throw new IllegalStateException("DATA_ENCRYPTION_KEY is required in production");
        return new Encryptor(missing ? DEV_KEY : key);
    }

    public byte[] rawKey() {
        return key.getEncoded();
    }

    public String encrypt(String plaintext) {
        try {
            byte[] iv = new byte[IV];
            random.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG * 8, iv));
            byte[] sealed = c.doFinal(plaintext.getBytes(StandardCharsets.UTF_8)); // ciphertext | tag
            int len = sealed.length - TAG;
            byte[] out = new byte[IV + sealed.length];
            System.arraycopy(iv, 0, out, 0, IV);
            System.arraycopy(sealed, len, out, IV, TAG);
            System.arraycopy(sealed, 0, out, IV + TAG, len);
            return Base64.getEncoder().encodeToString(out);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Encryption failed", e);
        }
    }

    public String decrypt(String payload) {
        try {
            byte[] in = Base64.getDecoder().decode(payload);
            int len = in.length - IV - TAG;
            byte[] sealed = new byte[len + TAG];
            System.arraycopy(in, IV + TAG, sealed, 0, len);
            System.arraycopy(in, IV, sealed, len, TAG);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG * 8, Arrays.copyOf(in, IV)));
            return new String(c.doFinal(sealed), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | RuntimeException e) {
            throw new IllegalStateException("Decryption failed", e);
        }
    }
}
