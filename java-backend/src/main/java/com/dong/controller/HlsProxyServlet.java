package com.dong.controller;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * HLS 代理 GET /api/video/hls?url=m3u8或ts地址
 *
 * 站内播放页（Vue + hls.js）直接拉上游 m3u8 会遇到两个问题：
 *   1. 上游没有 CORS 头，浏览器跨域拦截；
 *   2. 部分线路校验 Referer 防盗链。
 * 本接口由服务器代为请求（带 UA/Referer），并且：
 *   - m3u8：把里面的分片/子playlist/密钥地址全部改写成继续走本代理的相对地址
 *     （相对地址 "hls?url=..." 会自动落在当前路径下，经 Vite 代理或直连 Tomcat 都成立）；
 *   - ts/密钥等二进制：原样流式转发。
 */
@WebServlet("/api/video/hls")
public class HlsProxyServlet extends HttpServlet {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/156.0.0.0 Safari/537.36";

    /** m3u8 属性里的 URI="..."（EXT-X-KEY / EXT-X-MAP 等） */
    private static final Pattern ATTR_URI = Pattern.compile("URI=\"([^\"]+)\"");

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String url = req.getParameter("url");
        if (url == null || !(url.startsWith("http://") || url.startsWith("https://"))) {
            resp.sendError(HttpServletResponse.SC_BAD_REQUEST, "url must be http(s)");
            return;
        }

        HttpResponse<byte[]> upstream;
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(25))
                    .header("User-Agent", UA)
                    .header("Referer", "https://videox.bfmzdx.cn/")
                    .GET()
                    .build();
            upstream = HTTP.send(request, HttpResponse.BodyHandlers.ofByteArray());
        } catch (Exception e) {
            resp.sendError(HttpServletResponse.SC_BAD_GATEWAY, "upstream fetch failed");
            return;
        }
        if (upstream.statusCode() != 200) {
            resp.sendError(HttpServletResponse.SC_BAD_GATEWAY, "upstream HTTP " + upstream.statusCode());
            return;
        }

        byte[] body = upstream.body();
        // 以内容判断是否 playlist（有些上游 Content-Type 不规范）
        boolean isPlaylist = body.length > 7 && new String(body, 0, 7, StandardCharsets.US_ASCII).equals("#EXTM3U");

        resp.setHeader("Access-Control-Allow-Origin", "*");
        resp.setHeader("Cache-Control", "public, max-age=60");

        if (isPlaylist) {
            // 重定向后的最终地址作为相对路径解析基准
            URI base = upstream.uri();
            String text = new String(body, StandardCharsets.UTF_8);
            StringBuilder out = new StringBuilder(text.length() + 512);
            for (String line : text.split("\r?\n", -1)) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    out.append(line).append('\n');
                } else if (trimmed.startsWith("#")) {
                    // 改写属性里的 URI="..."
                    Matcher m = ATTR_URI.matcher(line);
                    StringBuilder sb = new StringBuilder();
                    while (m.find()) {
                        String abs = resolve(base, m.group(1));
                        m.appendReplacement(sb, Matcher.quoteReplacement("URI=\"" + proxyRef(abs) + "\""));
                    }
                    m.appendTail(sb);
                    out.append(sb).append('\n');
                } else {
                    out.append(proxyRef(resolve(base, trimmed))).append('\n');
                }
            }
            resp.setContentType("application/vnd.apple.mpegurl;charset=UTF-8");
            resp.getWriter().write(out.toString());
        } else {
            String ct = upstream.headers().firstValue("Content-Type").orElse("video/mp2t");
            // 上游常把 ts 标成 text/plain 还带 charset，统一纠正为 video/mp2t（hls.js 按二进制解封装）
            if (ct.toLowerCase().contains("charset") || ct.toLowerCase().startsWith("text/")) {
                ct = "video/mp2t";
            }
            resp.setContentType(ct);
            resp.setContentLength(body.length);
            resp.getOutputStream().write(body);
        }
    }

    /** 相对地址解析成绝对地址（http 开头原样；/ 开头补域名；其余按当前目录拼） */
    private static String resolve(URI base, String ref) {
        try {
            return base.resolve(ref.replace(" ", "%20")).toString();
        } catch (Exception e) {
            return ref;
        }
    }

    /** 生成继续走本代理的相对引用：hls?url=编码后的绝对地址 */
    private static String proxyRef(String absoluteUrl) {
        return "hls?url=" + URLEncoder.encode(absoluteUrl, StandardCharsets.UTF_8);
    }
}