package com.dong.util;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;

/**
 * “记住我”令牌工具：HMAC-SHA256 签名，防伪造/防篡改
 *
 * 令牌格式：userId.过期毫秒.HMAC(userId.过期毫秒, SECRET)
 *  - 只有后端知道 SECRET，客户端改 userId 或延长过期时间都会导致签名对不上
 *  - verify() 返回 userId；格式错/签名错/已过期返回 -1
 */
public final class RememberToken {

    /** 服务端密钥（不发给浏览器；换密钥=所有旧令牌全部作废） */
    private static final String SECRET = "DongZhiFangYingTing#RememberMe#2026";

    /** 有效期：7 天 */
    public static final int MAX_AGE_SECONDS = 7 * 24 * 3600;

    private RememberToken() {}

    /** 登录成功时签发 */
    public static String issue(long userId) {
        long expireAt = System.currentTimeMillis() + MAX_AGE_SECONDS * 1000L;
        String payload = userId + "." + expireAt;
        return payload + "." + hmac(payload);
    }

    /** 校验令牌，合法返回 userId，否则 -1 */
    public static long verify(String token) {
        if (token == null || token.isBlank()) return -1;
        String[] parts = token.split("\\.");
        if (parts.length != 3) return -1;
        try {
            long userId = Long.parseLong(parts[0]);
            long expireAt = Long.parseLong(parts[1]);
            if (expireAt < System.currentTimeMillis()) return -1; // 过期
            String expect = hmac(parts[0] + "." + parts[1]);
            // 常量时间比较，防时序攻击
            if (!MessageDigest.isEqual(expect.getBytes(StandardCharsets.UTF_8),
                    parts[2].getBytes(StandardCharsets.UTF_8))) return -1;
            return userId;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static String hmac(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] sig = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(sig);
        } catch (Exception e) {
            throw new IllegalStateException("HMAC 计算失败", e);
        }
    }
}
