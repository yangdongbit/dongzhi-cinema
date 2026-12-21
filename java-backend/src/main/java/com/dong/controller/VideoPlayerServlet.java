package com.dong.controller;

import com.dong.service.XbyService;
import com.dong.util.JsonUtil;
import com.dong.common.Result;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * 播放页 GET /player?url=剧集地址&platform=线路key&source=main|backup&name=片名
 *
 * 与 冬冬视频/网页版/server.py 的 /player 一致：
 *  1. 直连 m3u8（jsm3u8/jsyun 等）：返回内置 hls.js 播放页（走本站 HLS 代理防跨域/防盗链）；
 *  2. 解析播放器（tyjxbox 等）：服务端拉取远端 HTML 代理到本地域，关键是
 *     ① 注入 <base href="解析站/"> —— 远端页面里 libs/crypto-js、zwplayer 等都是相对路径，
 *        不注入 base 会 404 在我们自己的域下，播放器初始化直接失败（播放不了的根因）；
 *     ② 注入控制栏补丁 —— 站方控制栏隐藏后 pointer-events:none 且只监听自身 mousemove，
 *        隐藏后再也点不出来，补丁让鼠标移动/点击时重新唤出；
 *     代理失败时 302 回原站兜底。
 */
@WebServlet("/player")
public class VideoPlayerServlet extends HttpServlet {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private static final String PLAYER_ORIGIN = "https://tyjxbox.bfmzdx.cn/";

    /** 站方控制栏修复补丁（对应 Python 的 PLAYER_PATCH） */
    private static final String PLAYER_PATCH = """
            <style id="dd-controls-fix">
              #custom-controls.dd-show {
                opacity: 1 !important;
                transform: none !important;
                pointer-events: auto !important;
              }
            </style>
            <script id="dd-controls-keep">
            (function () {
              var hideTimer = null;
              function bar() { return document.getElementById('custom-controls'); }
              function locked() { return document.body && document.body.classList.contains('screen-locked'); }
              function show() {
                var el = bar();
                if (!el || locked()) return;
                el.classList.remove('controls-hidden');
                el.style.removeProperty('opacity');
                el.style.removeProperty('transform');
                el.style.removeProperty('pointer-events');
                el.classList.add('dd-show');
                clearTimeout(hideTimer);
                hideTimer = setTimeout(function () {
                  if (el.matches(':hover')) return;
                  el.classList.remove('dd-show');
                  el.classList.add('controls-hidden');
                }, 4000);
              }
              document.addEventListener('mousemove', show, true);
              document.addEventListener('pointerdown', show, true);
              document.addEventListener('touchstart', show, true);
              show();
            })();
            </script>
            <script id="dd-parent-bridge">
            (function () {
              if (window.parent === window) return;
              var alive = false, dead = false;
              function send(type) {
                try { window.parent.postMessage({ type: type }, '*'); } catch (e) {}
              }
              // 任意 video/audio 真正开播（媒体事件不冒泡，用捕获监听）
              document.addEventListener('playing', function () {
                if (!alive) { alive = true; send('dd-player-alive'); }
              }, true);
              // 站方解析失败会渲染 id=error-message 的错误层（"播放失败/请稍后重试"）
              var checks = 0;
              var timer = setInterval(function () {
                checks++;
                if (alive || dead || checks > 60) { clearInterval(timer); return; }
                var err = document.getElementById('error-message');
                if (err && err.offsetParent !== null) {
                  dead = true;
                  clearInterval(timer);
                  send('dd-player-dead');
                }
              }, 1000);
            })();
            </script>
            """;

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String url = req.getParameter("url");
        String platform = req.getParameter("platform");
        String source = "backup".equals(req.getParameter("source")) ? "backup" : "main";
        String name = req.getParameter("name");
        if (url == null || url.isBlank()) {
            JsonUtil.writeJson(resp, Result.fail("缺少参数 url"));
            return;
        }
        url = url.trim();

        // ① v2 令牌模式（与原版 handle_player 一致）：/player?url=v2.xxx&v=时间戳
        //    前端把 buildPlayUrl 结果里的 token 抽出来传进来，这里重新拼远端地址。
        //    之前把剧集原始地址当 url 传给远端，远端 JS 解不出 token → 播放源 401（播放不了的根因）。
        if (url.matches("v2\\.[A-Za-z0-9._\\-]+")) {
            String v = req.getParameter("v");
            String remote = PLAYER_ORIGIN + "?url=" + URLEncoder.encode(url, StandardCharsets.UTF_8);
            if (v != null && v.matches("\\d+")) {
                remote += "&v=" + v;
            }
            proxyPlayerHtml(resp, remote, PLAYER_ORIGIN);
            return;
        }

        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            JsonUtil.writeJson(resp, Result.fail("参数 url 必须是 http/https 剧集地址或 v2 令牌"));
            return;
        }

        String kind = XbyService.episodeKind(url, platform);
        if ("hls".equals(kind)) {
            // 直连原始 m3u8（不经过 buildPlayUrl，避免被包成 HTML 解析页）
            writeHlsPage(req, resp, url, name == null ? "视频播放" : name);
            return;
        }

        String playUrl;
        try {
            playUrl = XbyService.buildPlayUrl(url, platform, source);
        } catch (Exception e) {
            JsonUtil.writeJson(resp, Result.fail("生成播放地址失败：" + e.getMessage()));
            return;
        }

        // ② 兼容旧调用：/player?url=剧集地址&platform=... 时把 token 抽出来重走 ①
        if (playUrl.startsWith(PLAYER_ORIGIN)) {
            try {
                URI u = URI.create(playUrl);
                String query = u.getRawQuery() == null ? "" : u.getRawQuery();
                String token = null, ver = null;
                for (String kv : query.split("&")) {
                    int eq = kv.indexOf('=');
                    if (eq <= 0) continue;
                    String k = kv.substring(0, eq);
                    String val = java.net.URLDecoder.decode(kv.substring(eq + 1), StandardCharsets.UTF_8);
                    if ("url".equals(k)) token = val;
                    if ("v".equals(k)) ver = val;
                }
                if (token != null && token.matches("v2\\.[A-Za-z0-9._\\-]+")) {
                    String remote = PLAYER_ORIGIN + "?url=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
                    if (ver != null && ver.matches("\\d+")) remote += "&v=" + ver;
                    proxyPlayerHtml(resp, remote, PLAYER_ORIGIN);
                    return;
                }
            } catch (Exception ignore) {
                // 解析失败走下面的通用代理
            }
        }

        // ③ 其它解析站（dytt/jsjiexi）：直接代理播放地址
        proxyPlayerHtml(resp, playUrl, originOf(playUrl));
    }

    /** 代理远端播放页 HTML 到本地域（注入 base + 补丁），失败 302 回原站兜底 */
    private void proxyPlayerHtml(HttpServletResponse resp, String playUrl, String origin) throws IOException {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(playUrl))
                    .timeout(Duration.ofSeconds(20))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                            + "(KHTML, like Gecko) Chrome/141.0.0.0 Safari/537.36 Edg/141.0.0.0")
                    .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "zh-CN,zh;q=0.9")
                    .header("Referer", origin)
                    .GET()
                    .build();
            HttpResponse<byte[]> upstream = HTTP.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (upstream.statusCode() == 200) {
                String html = new String(upstream.body(), StandardCharsets.UTF_8);
                if (html.contains("<")) {
                    resp.setContentType("text/html;charset=UTF-8");
                    resp.setHeader("Cache-Control", "no-store");
                    resp.getWriter().write(injectPlayerPatch(html, origin));
                    return;
                }
            }
        } catch (Exception e) {
            System.err.println("[VideoPlayer] 代理失败，302 回原站：" + e.getMessage());
        }
        resp.sendRedirect(playUrl);
    }

    /** 取播放地址的 scheme://host/ 作为 base（tyjxbox / dytt / jsjiexi 通用） */
    private static String originOf(String playUrl) {
        try {
            URI u = URI.create(playUrl);
            return u.getScheme() + "://" + u.getAuthority() + "/";
        } catch (Exception e) {
            return PLAYER_ORIGIN;
        }
    }

    /** 注入 <base> 与控制栏补丁（对应 inject_player_patch） */
    private static String injectPlayerPatch(String html, String origin) {
        String base = "<base href=\"" + origin + "\">";
        if (html.contains("<head>")) {
            html = html.replaceFirst("<head>", java.util.regex.Matcher.quoteReplacement("<head>" + base));
        } else {
            html = base + html;
        }
        if (html.contains("</body>")) {
            return html.replaceFirst("</body>", java.util.regex.Matcher.quoteReplacement(PLAYER_PATCH + "</body>"));
        }
        return html + PLAYER_PATCH;
    }

    /** 内置 hls.js 播放页：m3u8 走本站 HLS 代理（防跨域/防盗链），Safari 原生 HLS 兜底 */
    private static void writeHlsPage(HttpServletRequest req, HttpServletResponse resp, String m3u8, String name) throws IOException {
        String safeName = name.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
        // 浏览器看到的上下文路径：Vite 代理会把 /java 改写成 /java_backend_war，
        // 用 X-Forwarded-Prefix 还原成 /java；直连 Tomcat 时就是 contextPath。两者都不能用相对路径。
        String prefix = req.getHeader("X-Forwarded-Prefix");
        if (prefix == null || !prefix.startsWith("/")) {
            prefix = req.getContextPath();
        }
        String proxied = prefix + "/api/video/hls?url=" + URLEncoder.encode(m3u8, StandardCharsets.UTF_8);
        String safeUrl = proxied.replace("\\", "\\\\").replace("\"", "\\\"");
        resp.setContentType("text/html;charset=UTF-8");
        resp.getWriter().write("""
                <!DOCTYPE html>
                <html lang="zh-CN">
                <head>
                <meta charset="UTF-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>%s - 冬至放映厅</title>
                <style>
                  html,body{margin:0;height:100%%;background:#000;color:#eee;font-family:system-ui,sans-serif}
                  .bar{padding:10px 16px;font-size:14px;background:#111;display:flex;justify-content:space-between}
                  .bar a{color:#f97316;text-decoration:none}
                  video{width:100%%;height:calc(100%% - 42px);display:block;background:#000}
                  .err{padding:40px;text-align:center;color:#f87171;display:none}
                </style>
                </head>
                <body>
                <div class="bar"><span>%s</span><a href="javascript:history.back()">← 返回</a></div>
                <video id="v" controls autoplay playsinline></video>
                <div class="err" id="err">播放失败：线路可能失效，请换一条线路试试</div>
                <script src="https://cdn.jsdelivr.net/npm/hls.js@1/dist/hls.min.js"></script>
                <script>
                  const src = "%s";
                  const video = document.getElementById('v');
                  function fail(){ document.getElementById('err').style.display='block'; }
                  if (video.canPlayType('application/vnd.apple.mpegurl')) {
                    video.src = src;
                    video.addEventListener('error', fail);
                  } else if (window.Hls && Hls.isSupported()) {
                    const hls = new Hls();
                    let recovered = false;
                    hls.loadSource(src);
                    hls.attachMedia(video);
                    hls.on(Hls.Events.ERROR, (e, data) => {
                      if (!data.fatal) return;
                      if (data.type === Hls.ErrorTypes.NETWORK_ERROR && !recovered) { recovered = true; hls.startLoad(); return; }
                      fail();
                    });
                  } else { fail(); }
                </script>
                </body>
                </html>
                """.formatted(safeName, safeName, safeUrl));
    }
}