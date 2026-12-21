package com.dong.util;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * JSON 工具类：读请求体 / 写响应体 / 请求外部 HTTP 接口（JDK 自带 HttpClient）
 */
public class JsonUtil {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    /** 把请求体里的 JSON 转成对象 */
    public static <T> T readBody(HttpServletRequest req, Class<T> clazz) throws IOException {
        return MAPPER.readValue(req.getReader(), clazz);
    }

    /** 把对象序列化成 JSON 写回响应 */
    public static void writeJson(HttpServletResponse resp, Object obj) throws IOException {
        resp.setContentType("application/json;charset=UTF-8");
        MAPPER.writeValue(resp.getWriter(), obj);
    }

    /** GET 一个外部接口并把返回解析成 JSON 树（用于调心月互联） */
    public static JsonNode getJson(String url) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("User-Agent", "Mozilla/5.0 (JavaEE-Final-Project)")
                .GET()
                .build();
        try {
            HttpResponse<String> resp = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
            return MAPPER.readTree(resp.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("请求被中断：" + url, e);
        }
    }

    /** 从 JSON 节点里按优先级取第一个非空文本字段（不同接口字段名不统一时用） */
    public static String firstText(JsonNode node, String... fields) {
        if (node != null) {
            for (String f : fields) {
                JsonNode v = node.get(f);
                if (v != null && !v.isNull() && !v.asText().isBlank()) {
                    return v.asText();
                }
            }
        }
        return "";
    }
}
