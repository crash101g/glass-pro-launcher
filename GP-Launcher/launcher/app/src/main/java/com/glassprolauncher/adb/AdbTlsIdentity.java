package com.glassprolauncher.adb;

import android.content.Context;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;

/** Per-device RSA-2048 keypair + self-signed X.509 v3 certificate for Android 11+ ADB Wi-Fi TLS. */
public final class AdbTlsIdentity {
    public final PrivateKey privateKey;
    public final String certPem;

    private static final String DIR = "adb_tls";
    private static final String KEY_FILE = "adb_key.pk8";
    private static final String CERT_FILE = "adb_cert.pem";

    private AdbTlsIdentity(PrivateKey privateKey, String certPem) {
        this.privateKey = privateKey;
        this.certPem = certPem;
    }

    public static boolean exists(Context context) {
        File dir = new File(context.getFilesDir(), DIR);
        return new File(dir, KEY_FILE).exists() && new File(dir, CERT_FILE).exists();
    }

    public static synchronized AdbTlsIdentity loadOrCreate(Context context) throws Exception {
        File dir = new File(context.getFilesDir(), DIR);
        File keyFile = new File(dir, KEY_FILE);
        File certFile = new File(dir, CERT_FILE);
        if (keyFile.exists() && certFile.exists()) {
            byte[] pk8 = readAll(keyFile);
            String pem = new String(readAll(certFile), StandardCharsets.UTF_8);
            PrivateKey key = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(pk8));
            return new AdbTlsIdentity(key, pem);
        }
        if (!dir.exists()) dir.mkdirs();
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048, new SecureRandom());
        KeyPair kp = kpg.generateKeyPair();
        byte[] certDer = buildSelfSignedCert(kp);
        String pem = "-----BEGIN CERTIFICATE-----\n"
                + Base64.encodeToString(certDer, Base64.DEFAULT)
                + "-----END CERTIFICATE-----\n";
        writeAll(keyFile, kp.getPrivate().getEncoded());
        writeAll(certFile, pem.getBytes(StandardCharsets.UTF_8));
        return new AdbTlsIdentity(kp.getPrivate(), pem);
    }

    private static byte[] buildSelfSignedCert(KeyPair kp) throws Exception {
        byte[] oidSha256Rsa = {0x2A, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xF7, 0x0D, 0x01, 0x01, 0x0B};
        byte[] algId = derSeq(derTlv(0x06, oidSha256Rsa), new byte[]{0x05, 0x00});
        byte[] oidCn = {0x55, 0x04, 0x03};
        byte[] name = derSeq(derTlv(0x31, derSeq(derTlv(0x06, oidCn), derTlv(0x0C, "GlassProLauncher".getBytes(StandardCharsets.UTF_8)))));
        byte[] validity = derSeq(
                derTlv(0x17, "250101000000Z".getBytes(StandardCharsets.US_ASCII)),
                derTlv(0x17, "491231235959Z".getBytes(StandardCharsets.US_ASCII)));
        byte[] serialBytes = new byte[8];
        new SecureRandom().nextBytes(serialBytes);
        serialBytes[0] &= 0x7F;
        if (serialBytes[0] == 0) serialBytes[0] = 1;
        byte[] version = derTlv(0xA0, derTlv(0x02, new byte[]{2}));
        byte[] tbs = derSeq(version, derTlv(0x02, serialBytes), algId, name, validity, name, kp.getPublic().getEncoded());
        Signature sig = Signature.getInstance("SHA256withRSA");
        sig.initSign(kp.getPrivate());
        sig.update(tbs);
        byte[] sigBytes = sig.sign();
        byte[] bitStr = new byte[sigBytes.length + 1];
        System.arraycopy(sigBytes, 0, bitStr, 1, sigBytes.length);
        return derSeq(tbs, algId, derTlv(0x03, bitStr));
    }

    private static byte[] derSeq(byte[]... items) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] item : items) out.write(item, 0, item.length);
        return derTlv(0x30, out.toByteArray());
    }

    private static byte[] derTlv(int tag, byte[] val) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(tag);
        int len = val.length;
        if (len < 0x80) {
            out.write(len);
        } else {
            int n = 0;
            int tmp = len;
            while (tmp > 0) { n++; tmp >>= 8; }
            out.write(0x80 | n);
            for (int i = n - 1; i >= 0; i--) out.write((len >> (8 * i)) & 0xFF);
        }
        out.write(val, 0, val.length);
        return out.toByteArray();
    }

    private static byte[] readAll(File f) throws Exception {
        try (FileInputStream in = new FileInputStream(f); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
            return out.toByteArray();
        }
    }

    private static void writeAll(File f, byte[] data) throws Exception {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(data);
        }
    }
}