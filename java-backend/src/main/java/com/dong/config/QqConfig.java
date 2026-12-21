package com.dong.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * QQ 扫码登录配置（读 classpath 的 qq.properties，支持 -D 系统属性覆盖）
 *
 * ⚠️ redirectUrl 必须与心月互联（qq.wch666.com）后台登记的回调地址完全一致！
 */
public class QqConfig {
    private static final Properties PROPS = new Properties();

    static {
        try (InputStream in = QqConfig.class.getClassLoader().getResourceAsStream("qq.properties")) {
            if (in != null) {
                // 必须按 UTF-8 读，否则中文（如 token 占位符）会乱码
                PROPS.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            System.err.println("[QqConfig] 读取 qq.properties 失败：" + e.getMessage());
        }
    }

    private static String get(String key) {
        // 优先取 JVM 启动参数（-Dqq.token=xxx），其次配置文件
        return System.getProperty(key, PROPS.getProperty(key, ""));
    }

    /** 心月互联 API 地址 */
    public static String baseUrl() { return get("qq.baseUrl"); }

    /** 平台 token（在心月互联登记回调地址后获得，有有效期） */
    public static String token() { return get("qq.token"); }

    /** 扫码成功后浏览器跳回的前端页面（Vue 登录页） */
    public static String frontendUrl() { return get("qq.frontendUrl"); }

    /** 拼出扫码页地址：用户浏览器跳到这个 URL 展示二维码 */
    public static String buildLoginUrl() {
        return baseUrl() + "/qq.php?token=" + token() + "&msg=dongzhi&display=pc";
    }

    /** 拼出 code 换用户信息的接口地址（code 一次性，用过即作废） */
    public static String buildUserInfoUrl(String code) {
        return baseUrl() + "/get_user_info.php?code=" + code;
    }
}
