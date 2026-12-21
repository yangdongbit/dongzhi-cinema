package com.dong.config;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Properties;

/**
 * 大模型配置（读 classpath 的 ai.properties，支持 -D 系统属性覆盖）
 * 阿里云千问 OpenAI 兼容接口，配合 LangChain4j 使用
 */
public class AiConfig {
    private static final Properties PROPS = new Properties();

    static {
        try (InputStream in = AiConfig.class.getClassLoader().getResourceAsStream("ai.properties")) {
            if (in != null) {
                // 按 UTF-8 读，避免中文注释/占位符乱码
                PROPS.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            System.err.println("[AiConfig] 读取 ai.properties 失败：" + e.getMessage());
        }
    }

    private static String get(String key) {
        // 优先取 JVM 启动参数（-Dai.apiKey=xxx），其次配置文件
        return System.getProperty(key, PROPS.getProperty(key, "")).trim();
    }

    /** OpenAI 兼容接口地址 */
    public static String baseUrl() { return get("ai.baseUrl"); }

    /** API Key（在 ai.properties 里填） */
    public static String apiKey() { return get("ai.apiKey"); }

    /** 模型名 */
    public static String model() { return get("ai.model"); }

    /** 视觉（多模态）模型名：评论配图分析用，缺省 qwen-vl-max */
    public static String visionModel() {
        String v = get("ai.visionModel");
        return v.isBlank() ? "qwen-vl-max" : v;
    }

    public static double temperature() {
        try { return Double.parseDouble(get("ai.temperature")); }
        catch (NumberFormatException e) { return 0.7; }
    }

    public static int timeoutSeconds() {
        try { return Integer.parseInt(get("ai.timeout")); }
        catch (NumberFormatException e) { return 120; }
    }

    /** key 是否已配置（没配时接口给出友好提示而不是抛异常） */
    public static boolean ready() {
        return !apiKey().isBlank();
    }
}
