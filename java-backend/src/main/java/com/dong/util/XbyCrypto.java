package com.dong.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;

/**
 * 小北云视频接口加解密工具（Java 复刻自 冬冬视频/获取视频列表.py，纯 JDK 实现）
 *
 * 报文结构：38字节会话种子 + 外层混淆(AES密文+HMAC) -> 小写字母表 Base32
 * 密钥体系：两组混淆常量推出主密钥 D，再对种子做多轮 HMAC-SHA256 派生
 *          aes / mac / inner / outer 四把会话密钥。
 * 另含 v2 播放令牌（encrypt_play_token）与搜索授权 RSA-OAEP-SHA256 证明。
 */
public final class XbyCrypto {

    private XbyCrypto() { }

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String B32 = "abcdefghijklmnopqrstuvwxyz234567";
    /** proof_bundle 里 3 个 RSA 公钥的分隔符（零宽字符） */
    public static final String PROOF_SEPARATOR = "\u200b\u2060\u200c";

    /* ===================== 混淆常量（与 Python 完全一致） ===================== */

    private static final int[] O = {216, 51, 249, 229, 142, 221, 205, 13, 146, 90, 2, 158, 55, 226, 28, 223,
            248, 143, 228, 144, 254, 124, 239, 234, 218, 220, 148, 137, 213, 81, 127, 119};
    private static final int[] C = {86, 220, 243, 159, 188, 81, 101, 92, 29, 112, 137, 216, 122, 176, 22, 174,
            46, 140, 40, 243, 154, 183, 50, 6, 116, 88, 225, 90, 55, 178, 174, 66};
    private static final int[] V1_RAW = {210, 173, 171, 122, 82, 12, 253, 201, 141, 129,
            117, 37, 3, 228, 239, 231, 202, 45, 112};

    private static final byte[] D = deriveKeyMaterial();
    private static final byte[] V1_SECRET = v1Secret();
    private static final byte[] V1_AES_KEY = sha256(cat(V1_SECRET, "|aes".getBytes(StandardCharsets.UTF_8)));
    private static final byte[] V1_HMAC_KEY = sha256(cat(V1_SECRET, "|hmac".getBytes(StandardCharsets.UTF_8)));

    /* ===================== 基础原语 ===================== */

    private static byte[] sha256(byte[] data) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(data);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static byte[] hmac(byte[] message, byte[] key) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(message);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** 拼接任意段（byte[] 或 int[]），统一转成字节 */
    private static byte[] cat(Object... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (Object p : parts) {
            if (p instanceof byte[] b) {
                out.writeBytes(b);
            } else if (p instanceof int[] a) {
                for (int v : a) out.write(v & 0xFF);
            } else {
                throw new IllegalArgumentException("不支持的拼接类型");
            }
        }
        return out.toByteArray();
    }

    private static byte[] sub(byte[] data, int from, int to) {
        return Arrays.copyOfRange(data, from, to);
    }

    private static byte[] reversed(byte[] data) {
        byte[] out = new byte[data.length];
        for (int i = 0; i < data.length; i++) out[i] = data[data.length - 1 - i];
        return out;
    }

    private static int rotl8(int value, int count) {
        count &= 7;
        value &= 0xFF;
        return count == 0 ? value : ((value << count) | (value >>> (8 - count))) & 0xFF;
    }

    private static byte[] longToBytes8(long v) {
        byte[] out = new byte[8];
        for (int i = 7; i >= 0; i--) { out[i] = (byte) (v & 0xFF); v >>>= 8; }
        return out;
    }

    private static byte[] randomBytes(int n) {
        byte[] b = new byte[n];
        RANDOM.nextBytes(b);
        return b;
    }

    private static byte[] xorBytes(byte[] a, byte[] b) {
        byte[] out = new byte[a.length];
        for (int i = 0; i < a.length; i++) out[i] = (byte) (a[i] ^ b[i]);
        return out;
    }

    /* ===================== 密钥派生 ===================== */

    private static byte[] deriveKeyMaterial() {
        byte[] material = new byte[64];
        for (int t = 0; t < 32; t++) {
            int a = (O[(5 * t + 3) & 31] ^ ((73 * t + 41) & 0xFF)) & 0xFF;
            int b = (C[(11 * t + 7) & 31] + ((29 * t + 113) & 0xFF)) & 0xFF;
            material[2 * t] = (byte) a;
            material[2 * t + 1] = (byte) rotl8(b, t % 5 + 1);
        }
        byte[] seed = sha256(material);
        return hmac(cat(reversed(material), new int[]{113, 57, 211, 4, 166, 92, 31, 233}), seed);
    }

    private static byte[] v1Secret() {
        byte[] out = new byte[V1_RAW.length];
        for (int i = 0; i < V1_RAW.length; i++) {
            out[i] = (byte) (V1_RAW[i] ^ ((37 * (i + 11) + 19) & 0xFF));
        }
        return out;
    }

    /** 四把会话密钥：aes / mac / inner / outer */
    private static Map<String, byte[]> deriveSessionKeys(byte[] seed) {
        byte[] t = hmac(cat(new int[]{147, 23, 196, 81, 42, 239, 6}, seed), D);
        byte[] r = sha256(cat(t, reversed(seed), sub(D, 5, 21), new int[]{61, 170, 9, 244, 125}));
        byte[] n = hmac(cat(sub(seed, 9, 25), sub(seed, 1, 9), sub(seed, 25, 37),
                new int[]{167 ^ (seed[37] & 0xFF)}, sub(t, 0, 16)), r);
        byte[] i = hmac(cat(r, reversed(t), seed), n);
        byte[] a = cat(sub(seed, 0, 9), sub(seed, 25, 38));
        Map<String, byte[]> keys = new LinkedHashMap<>();
        keys.put("aes", hmac(cat(new int[]{17, 162, 60, 213}, a), i));
        keys.put("mac", hmac(cat(new int[]{77, 9, 238, 49}, a), i));
        keys.put("inner", hmac(cat(new int[]{139, 94, 21, 199}, a), i));
        keys.put("outer", hmac(cat(new int[]{226, 51, 128, 109}, a), i));
        return keys;
    }

    /* ===================== Base32（小写字母表，无填充） ===================== */

    private static String b32encode(byte[] data) {
        StringBuilder out = new StringBuilder();
        int acc = 0, bits = 0;
        for (byte b : data) {
            acc = (acc << 8) | (b & 0xFF);
            bits += 8;
            while (bits >= 5) {
                bits -= 5;
                out.append(B32.charAt((acc >>> bits) & 31));
            }
            acc &= bits > 0 ? (1 << bits) - 1 : 0;
        }
        if (bits > 0) out.append(B32.charAt((acc << (5 - bits)) & 31));
        return out.toString();
    }

    private static byte[] b32decode(String text) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int acc = 0, bits = 0;
        for (char ch : text.toCharArray()) {
            int index = B32.indexOf(ch);
            if (index < 0) throw new IllegalArgumentException("加密数据格式错误");
            acc = (acc << 5) | index;
            bits += 5;
            if (bits >= 8) {
                bits -= 8;
                out.write((acc >>> bits) & 0xFF);
                acc &= bits > 0 ? (1 << bits) - 1 : 0;
            }
        }
        if (bits > 0 && acc != 0) throw new IllegalArgumentException("加密数据格式错误");
        byte[] data = out.toByteArray();
        if (!b32encode(data).equals(text)) throw new IllegalArgumentException("加密数据格式错误");
        return data;
    }

    /* ===================== 密钥流 XOR 与外层混淆 ===================== */

    private static byte[] keystream(byte[] key, int length, byte[] seed) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] block = new byte[0];
        int counter = 1;
        while (out.size() < length) {
            byte[] ctr = {(byte) (counter >>> 24), (byte) (counter >>> 16), (byte) (counter >>> 8), (byte) counter};
            block = hmac(cat(block, seed, ctr), key);
            out.writeBytes(block);
            counter++;
        }
        return sub(out.toByteArray(), 0, length);
    }

    private static byte[] xorStream(byte[] data, byte[] key, byte[] seed) {
        return xorBytes(data, keystream(key, data.length, seed));
    }

    private static byte[] rotateLeft(byte[] data, int count) {
        if (data.length == 0) return data;
        count %= data.length;
        return cat(sub(data, count, data.length), sub(data, 0, count));
    }

    private static byte[] reverseChunks(byte[] data, int size) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int i = 0; i < data.length; i += size) {
            out.writeBytes(reversed(sub(data, i, Math.min(i + size, data.length))));
        }
        return out.toByteArray();
    }

    private static byte[] swapNibbles(byte[] data) {
        byte[] out = new byte[data.length];
        for (int i = 0; i < data.length; i++) {
            out[i] = (byte) (((data[i] << 4) | ((data[i] & 0xFF) >>> 4)) & 0xFF);
        }
        return out;
    }

    /** 解密方向的外层还原 */
    private static byte[] outerTransform(byte[] data, byte[] key, byte[] seed, int flags) {
        int offset = (((key[0] & 0xFF) << 8) | (key[1] & 0xFF)) % data.length;
        data = rotateLeft(data, offset != 0 ? data.length - offset : 0);
        if ((flags & 2) != 0) data = swapNibbles(data);
        if ((flags & 1) != 0) data = reverseChunks(data, 5 + (key[2] & 0xFF) % 12);
        return xorStream(data, key, cat(seed, new int[]{79, 169, 49}));
    }

    /** 加密方向的外层包装 */
    private static byte[] outerWrap(byte[] data, byte[] key, byte[] seed, int flags) {
        data = xorStream(data, key, cat(seed, new int[]{79, 169, 49}));
        if ((flags & 1) != 0) data = reverseChunks(data, 5 + (key[2] & 0xFF) % 12);
        if ((flags & 2) != 0) data = swapNibbles(data);
        int offset = (((key[0] & 0xFF) << 8) | (key[1] & 0xFF)) % data.length;
        return rotateLeft(data, offset);
    }

    /* ===================== AES-CBC + PKCS7（手动实现，便于精确对齐） ===================== */

    private static byte[] aesCbc(int mode, byte[] key, byte[] iv, byte[] data) {
        try {
            Cipher cipher = Cipher.getInstance("AES/CBC/NoPadding");
            cipher.init(mode, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
            return cipher.doFinal(data);
        } catch (Exception e) {
            throw new IllegalStateException("AES 运算失败：" + e.getMessage(), e);
        }
    }

    private static byte[] pkcs7Pad(byte[] data) {
        int padLen = 16 - data.length % 16;
        byte[] out = Arrays.copyOf(data, data.length + padLen);
        Arrays.fill(out, data.length, out.length, (byte) padLen);
        return out;
    }

    private static byte[] pkcs7Unpad(byte[] data) {
        if (data.length == 0 || data.length % 16 != 0) throw new IllegalArgumentException("响应结构异常");
        int padLen = data[data.length - 1] & 0xFF;
        if (padLen < 1 || padLen > 16 || padLen > data.length) throw new IllegalArgumentException("响应结构异常");
        return sub(data, 0, data.length - padLen);
    }

    /* ===================== 报文加解密 ===================== */

    /** 把请求 JSON 加密成 Base32 报文（对应 encrypt_payload） */
    public static String encryptPayload(String json) {
        long now = System.currentTimeMillis();
        byte[] prefix = randomBytes(16);
        byte[] nonce = randomBytes(12);
        int flags = nonce[11] & 3;
        byte[] seed = cat(new int[]{3}, longToBytes8(now), prefix, nonce, new int[]{flags});
        Map<String, byte[]> keys = deriveSessionKeys(seed);

        byte[] plain = json.getBytes(StandardCharsets.UTF_8);
        byte[] padding = randomBytes(32);
        int padLen = 8 + (padding[0] & 0xFF) % 24;
        byte[] lenHead = {(byte) (plain.length >>> 24), (byte) (plain.length >>> 16),
                (byte) (plain.length >>> 8), (byte) plain.length};
        byte[] mixed = cat(lenHead, plain, sub(padding, 1, 1 + padLen));
        mixed = xorStream(mixed, keys.get("inner"), cat(seed, new int[]{105, 55}));

        byte[] iv = randomBytes(16);
        byte[] cipher = aesCbc(Cipher.ENCRYPT_MODE, keys.get("aes"), iv, pkcs7Pad(mixed));

        byte[] trailer = randomBytes(32);
        int trailerLen = 8 + (trailer[0] & 0xFF) % 24;
        byte[] body = cat(iv, new int[]{trailerLen}, sub(trailer, 1, 1 + trailerLen), cipher);
        byte[] mac = hmac(cat(seed, body), keys.get("mac"));
        return b32encode(cat(seed, outerWrap(cat(body, mac), keys.get("outer"), seed, flags)));
    }

    /** 解开响应报文，返回 JSON 树（对应 decrypt_payload，含恒时 HMAC 校验） */
    public static JsonNode decryptPayload(String text) throws Exception {
        byte[] data = b32decode(text.trim());
        if (data.length < 111) throw new IllegalArgumentException("响应数据长度不足");
        byte[] seed = sub(data, 0, 38);
        if (seed[0] != 3) throw new IllegalArgumentException("响应格式版本不支持");
        int flags = seed[37] & 0xFF;
        if (flags > 3) throw new IllegalArgumentException("响应格式标记异常");
        Map<String, byte[]> keys = deriveSessionKeys(seed);

        byte[] body = outerTransform(sub(data, 38, data.length), keys.get("outer"), seed, flags);
        byte[] payload = sub(body, 0, body.length - 32);
        byte[] mac = sub(body, body.length - 32, body.length);
        if (!MessageDigest.isEqual(mac, hmac(cat(seed, payload), keys.get("mac")))) {
            throw new IllegalArgumentException("响应校验失败");
        }

        byte[] iv = sub(payload, 0, 16);
        int padLen = payload[16] & 0xFF;
        if (padLen < 8 || padLen >= 32) throw new IllegalArgumentException("响应结构异常");
        byte[] cipher = sub(payload, 17 + padLen, payload.length);
        if (cipher.length == 0 || cipher.length % 16 != 0) throw new IllegalArgumentException("响应结构异常");
        byte[] plain = pkcs7Unpad(aesCbc(Cipher.DECRYPT_MODE, keys.get("aes"), iv, cipher));

        byte[] inner = xorStream(plain, keys.get("inner"), cat(seed, new int[]{105, 55}));
        int length = ((inner[0] & 0xFF) << 24) | ((inner[1] & 0xFF) << 16) | ((inner[2] & 0xFF) << 8) | (inner[3] & 0xFF);
        if (length < 0 || 4 + length > inner.length) throw new IllegalArgumentException("响应内容异常");
        JsonNode node = MAPPER.readTree(new String(inner, 4, length, StandardCharsets.UTF_8));
        if (!node.isObject()) throw new IllegalArgumentException("响应内容异常");
        return node;
    }

    /* ===================== v2 播放令牌 ===================== */

    /** 把 {"url": 剧集地址} 加密成 v2 令牌（对应 encrypt_play_token） */
    public static String encryptPlayToken(String url) throws Exception {
        String json = MAPPER.writeValueAsString(Map.of("url", url));
        long timestamp = System.currentTimeMillis();
        byte[] head = randomBytes(16);
        byte[] nonce = randomBytes(16);
        byte[] padding = randomBytes(32);
        int padLen = 8 + (padding[0] & 0xFF) % 24;
        byte[] cipher = aesCbc(Cipher.ENCRYPT_MODE, V1_AES_KEY, nonce,
                pkcs7Pad(json.getBytes(StandardCharsets.UTF_8)));
        byte[] body = cat(new int[]{2}, longToBytes8(timestamp), nonce,
                new int[]{padLen}, sub(padding, 1, 1 + padLen), cipher);
        body = cat(body, hmac(body, V1_HMAC_KEY));
        byte[] mask = sha256(cat(V1_SECRET, "|mix|".getBytes(StandardCharsets.UTF_8), head));
        byte[] masked = new byte[body.length];
        for (int i = 0; i < body.length; i++) masked[i] = (byte) (body[i] ^ mask[i % mask.length]);
        return b32encode(cat(head, masked));
    }

    /* ===================== 搜索授权证明（RSA-OAEP-SHA256） ===================== */

    private static String b64url(byte[] data) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(data);
    }

    /** 生成单段 part 的工作量证明（对应 _make_proof） */
    public static Map<String, Object> makeProof(String ticket, String part, String bundlePart) throws Exception {
        long timestamp = System.currentTimeMillis();
        byte[] nonce = randomBytes(32);
        byte[] partDigest = sub(sha256(part.getBytes(StandardCharsets.UTF_8)), 0, 16);
        byte[] message = cat(new int[]{1}, longToBytes8(timestamp), partDigest, nonce);

        String b64 = bundlePart + "====".substring(0, (4 - bundlePart.length() % 4) % 4);
        byte[] der = Base64.getDecoder().decode(b64);
        PublicKey publicKey = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
        Cipher rsa = Cipher.getInstance("RSA/ECB/OAEPPadding");
        rsa.init(Cipher.ENCRYPT_MODE, publicKey,
                new OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT));
        String cipherText = b64url(rsa.doFinal(message));

        String macText = "search-part-proof-v1|" + ticket + "|" + part + "|" + timestamp + "|" + cipherText;
        String mac = b64url(hmac(macText.getBytes(StandardCharsets.UTF_8), nonce));

        Map<String, Object> proof = new LinkedHashMap<>();
        proof.put("timestamp", timestamp);
        proof.put("cipher", cipherText);
        proof.put("mac", mac);
        return proof;
    }
}
