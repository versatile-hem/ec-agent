package com.ek.app.autolabel;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Encrypts the sellers' Flipkart secrets before they reach the database (AES-256-GCM). The key comes from
 * AUTOLABEL_SECRET_KEY on the server, so a copy of the database alone does not reveal any secret.
 */
@Component
public class SecretBox {

    static final String DEV_KEY = "dev-autolabel-key-change-me";
    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();

    private final boolean devKey;
    private final boolean cloud;

    public SecretBox(@Value("${autolabel.secret-key:}") String secret, org.springframework.core.env.Environment env) {
        this.devKey = secret == null || secret.isBlank() || secret.equals(DEV_KEY);
        this.key = new SecretKeySpec(sha256(devKey ? DEV_KEY : secret), "AES");
        this.cloud = env.acceptsProfiles(org.springframework.core.env.Profiles.of("cloud"));
    }

    public String encrypt(String plain) {
        if (devKey && cloud) {
            throw new IllegalStateException("AUTOLABEL_SECRET_KEY is not set on the server, so Flipkart secrets cannot be stored safely yet");
        }
        try {
            byte[] iv = new byte[12];
            random.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
            byte[] enc = c.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] out = new byte[iv.length + enc.length];
            System.arraycopy(iv, 0, out, 0, iv.length);
            System.arraycopy(enc, 0, out, iv.length, enc.length);
            return Base64.getEncoder().encodeToString(out);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("could not encrypt", e);
        }
    }

    public String decrypt(String stored) {
        try {
            byte[] in = Base64.getDecoder().decode(stored);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, in, 0, 12));
            return new String(c.doFinal(in, 12, in.length - 12), StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException e) {
            throw new IllegalStateException("could not decrypt the stored secret (was AUTOLABEL_SECRET_KEY changed?)", e);
        }
    }

    public static byte[] sha256(String s) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static String sha256Hex(String s) {
        return java.util.HexFormat.of().formatHex(sha256(s));
    }
}
