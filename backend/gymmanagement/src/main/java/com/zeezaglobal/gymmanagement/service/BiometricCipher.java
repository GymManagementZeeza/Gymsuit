package com.zeezaglobal.gymmanagement.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * AES-256-GCM for fingerprint data at rest. The key comes from APP_BIOMETRIC_KEY, or the JWT secret when
 * that is unset. Changing it makes stored copies unreadable, so blocked members would need re-enrolling.
 */
@Component
public class BiometricCipher {

    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    public BiometricCipher(@Value("${app.biometric.key:}") String biometricKey,
                           @Value("${app.jwt.secret}") String jwtSecret) throws GeneralSecurityException {
        String secret = biometricKey.isBlank() ? jwtSecret : biometricKey;
        key = new SecretKeySpec(MessageDigest.getInstance("SHA-256")
                .digest(("gymsuit-biometrics:" + secret).getBytes(StandardCharsets.UTF_8)), "AES");
    }

    public String encrypt(String plain) {
        byte[] iv = new byte[12];
        random.nextBytes(iv);
        byte[] sealed = run(Cipher.ENCRYPT_MODE, iv, plain.getBytes(StandardCharsets.UTF_8));
        byte[] out = Arrays.copyOf(iv, iv.length + sealed.length);
        System.arraycopy(sealed, 0, out, iv.length, sealed.length);
        return Base64.getEncoder().encodeToString(out);
    }

    public String decrypt(String stored) {
        byte[] in = Base64.getDecoder().decode(stored);
        return new String(run(Cipher.DECRYPT_MODE, Arrays.copyOf(in, 12), Arrays.copyOfRange(in, 12, in.length)),
                StandardCharsets.UTF_8);
    }

    private byte[] run(int mode, byte[] iv, byte[] data) {
        try {
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, key, new GCMParameterSpec(128, iv));
            return cipher.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not process biometric data", e);
        }
    }
}
