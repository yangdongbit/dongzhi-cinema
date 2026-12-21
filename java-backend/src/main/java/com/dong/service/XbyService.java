package com.dong.service;

import com.dong.util.RedisUtil;
import com.dong.util.XbyCrypto;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 小北云视频服务（Java 复刻 冬冬视频/获取视频列表.py）
 *
 * 搜索前必须完成四步"搜索授权"握手：
 *   search_batch_open -> search_batch_part ×3（RSA证明）-> search_batch_poll 轮询 -> search
 * grant 与关键词绑定，缓存 30 分钟；搜索结果缓存 12 小时。
 *
 * 两级缓存：内存（最快）→ Redis（跨重启持久，首次握手过的片
 * 重启 Tomcat 后再看详情依然秒回）→ 上游（四步握手，5~10 秒）。
 * Redis 没启动时自动降级只用内存缓存，搜索主流程不受影响。
 */
public class XbyService {

    private static final String API_URL = "https://videoapi.flymusics.cn/encode";
    private static final String ORIGIN = "https://videox.bfmzdx.cn";
    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/156.0.0.0 Safari/537.36";

    private static final String PLAYER_BASE = "https://tyjxbox.bfmzdx.cn/?url=";
    private static final String DYTT_PLAY_BASE = "https://vip.dyttzyplay.com/?url=";
    private static final String JIEJI_PLAY_BASE = "https://jsjiexi.apivideo.bfmzdx.cn/play/?url=";
    private static final List<String> MAIN_ENCRYPTED = List.of("qq", "qiyi", "youku", "mgtv", "bilibili");
    private static final List<String> DIRECT = List.of("jsyun", "jsm3u8");
    private static final List<String> DYTT_HOSTS = List.of("dytt-cine.com", "dytt-cinema.com", "dytt-hot.com",
            "dytt-tvs.com", "dytt-kan.com", "dytt-network.com");

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    /** grant 缓存：关键词 -> [grant, 过期毫秒] */
    private static final Map<String, Object[]> GRANT_CACHE = new ConcurrentHashMap<>();
    /** 搜索结果缓存：source|kw|page -> [JsonNode, 过期毫秒] */
    private static final Map<String, Object[]> SEARCH_CACHE = new ConcurrentHashMap<>();

    /** 缓存时长：grant 30 分钟（上游未明确有效期，searchOnce 失效会自动重取）；结果 12 小时 */
    private static final int GRANT_TTL_SECONDS = 30 * 60;
    private static final int SEARCH_TTL_SECONDS = 12 * 3600;
    private static final String REDIS_GRANT_PREFIX = "xby:grant:";
    private static final String REDIS_SEARCH_PREFIX = "xby:search:";

    /* ===================== 加密 HTTP 通道 ===================== */

    /** 加密请求 -> POST -> 解密响应（对应 Python 的 _post） */
    private static JsonNode post(Map<String, Object> payload) throws Exception {
        String body = XbyCrypto.encryptPayload(MAPPER.writeValueAsString(payload));
        HttpRequest request = HttpRequest.newBuilder(URI.create(API_URL))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "text/plain;charset=UTF-8")
                .header("Accept", "*/*")
                .header("Origin", ORIGIN)
                .header("Referer", ORIGIN + "/")
                .header("User-Agent", UA)
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.US_ASCII))
                .build();
        HttpResponse<String> resp = HTTP.send(request, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() != 200) {
            String message;
            try {
                JsonNode err = XbyCrypto.decryptPayload(resp.body());
                message = err.path("error").asText(err.path("msg").asText(""));
            } catch (Exception e) {
                message = resp.body().substring(0, Math.min(200, resp.body().length()));
            }
            throw new IllegalStateException("接口返回 HTTP " + resp.statusCode() + ": " + message);
        }
        JsonNode result = XbyCrypto.decryptPayload(resp.body());
        if (result.path("ok").isBoolean() && !result.path("ok").asBoolean()
                || result.hasNonNull("error") && !result.path("error").asText("").isEmpty()) {
            throw new IllegalStateException("接口错误: "
                    + result.path("error").asText(result.path("msg").asText("")));
        }
        return result;
    }

    /* ===================== 搜索授权（四步握手） ===================== */

    private static String acquireSearchGrant(String keyword) throws Exception {
        // ① open：拿 ticket / parts / proof_bundle
        JsonNode opened = post(Map.of("action", "search_batch_open", "wd", keyword));
        String ticket = opened.path("ticket").asText("");
        JsonNode parts = opened.path("parts");
        String[] bundle = opened.path("proof_bundle").asText("").split(XbyCrypto.PROOF_SEPARATOR, -1);
        if (ticket.isEmpty() || !parts.isArray() || parts.size() != 3 || bundle.length != parts.size()) {
            throw new IllegalStateException("获取搜索票据失败");
        }

        // ② part ×3：RSA-OAEP 证明换 receipt
        List<String> receipts = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            String part = parts.get(i).asText();
            Map<String, Object> req = new LinkedHashMap<>();
            req.put("action", "search_batch_part");
            req.put("ticket", ticket);
            req.put("part", part);
            req.put("proof", XbyCrypto.makeProof(ticket, part, bundle[i]));
            JsonNode r = post(req);
            String receipt = r.path("receipt").asText("");
            if (receipt.isEmpty()) throw new IllegalStateException("搜索证明校验失败");
            receipts.add(receipt);
        }

        // ③ poll：每 1.1 秒轮询，最长 240 秒
        long deadline = System.currentTimeMillis() + 240_000;
        String grant = "";
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(1100);
            JsonNode poll = post(Map.of("action", "search_batch_poll", "ticket", ticket, "receipts", receipts));
            String g = poll.path("search_grant").asText("");
            if (!g.isEmpty()) grant = g;
            if (poll.path("complete").asBoolean(false)) {
                if (grant.isEmpty()) throw new IllegalStateException("搜索授权获取失败");
                return grant;
            }
        }
        throw new IllegalStateException("等待搜索授权超时");
    }

    private static String grantFor(String keyword) throws Exception {
        // ① 内存
        Object[] cached = GRANT_CACHE.get(keyword);
        if (cached != null && (long) cached[1] > System.currentTimeMillis()) {
            return (String) cached[0];
        }
        // ② Redis（重启 Tomcat 后免再握手）。key 带哈希防片名里的空格/特殊字符
        String redisKey = REDIS_GRANT_PREFIX + md5(keyword);
        String fromRedis = RedisUtil.get(redisKey);
        if (fromRedis != null && !fromRedis.isEmpty()) {
            GRANT_CACHE.put(keyword, new Object[]{fromRedis, System.currentTimeMillis() + GRANT_TTL_SECONDS * 1000L});
            return fromRedis;
        }
        // ③ 上游四步握手（慢，同关键词并发只放一个进去）
        synchronized (XbyService.class) {
            cached = GRANT_CACHE.get(keyword);
            if (cached != null && (long) cached[1] > System.currentTimeMillis()) {
                return (String) cached[0];
            }
            String grant = acquireSearchGrant(keyword);
            GRANT_CACHE.put(keyword, new Object[]{grant, System.currentTimeMillis() + GRANT_TTL_SECONDS * 1000L});
            RedisUtil.setex(redisKey, GRANT_TTL_SECONDS, grant);
            return grant;
        }
    }

    /** key 摘要：中文/空格片名转成安全的 Redis key */
    private static String md5(String text) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("MD5")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return String.valueOf(text.hashCode());
        }
    }

    /* ===================== 搜索 ===================== */

    /**
     * 搜索视频（对应 search_videos），返回解密后的原始结果：list / total / pagecount。
     * grant 过期时自动重取一次。
     */
    public static JsonNode search(String keyword, String source, int page) throws Exception {
        String cacheKey = source + "|" + keyword + "|" + page;
        // ① 内存（毫秒级）
        Object[] cached = SEARCH_CACHE.get(cacheKey);
        if (cached != null && (long) cached[1] > System.currentTimeMillis()) {
            return (JsonNode) cached[0];
        }
        // ② Redis：整份解密后的原始 JSON，命中免握手免上游，重启也不丢
        String redisKey = REDIS_SEARCH_PREFIX + source + ":" + md5(keyword) + ":" + page;
        String json = RedisUtil.get(redisKey);
        if (json != null && !json.isEmpty()) {
            try {
                JsonNode result = MAPPER.readTree(json);
                if (result.path("list").isArray()) {
                    SEARCH_CACHE.put(cacheKey, new Object[]{result, System.currentTimeMillis() + SEARCH_TTL_SECONDS * 1000L});
                    return result;
                }
            } catch (Exception ignored) {
                RedisUtil.del(redisKey); // 缓存损坏就当没有
            }
        }
        // ③ 上游
        JsonNode result = searchOnce(keyword, source, page, grantFor(keyword));
        String text = MAPPER.writeValueAsString(result);
        SEARCH_CACHE.put(cacheKey, new Object[]{result, System.currentTimeMillis() + SEARCH_TTL_SECONDS * 1000L});
        RedisUtil.setex(redisKey, SEARCH_TTL_SECONDS, text);
        return result;
    }

    private static JsonNode searchOnce(String keyword, String source, int page, String grant) throws Exception {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("action", "search");
        req.put("source", source);
        req.put("pg", page);
        req.put("wd", keyword);
        req.put("search_grant", grant);
        try {
            return post(req);
        } catch (IllegalStateException e) {
            // grant 可能过期：内存 + Redis 一起作废，重取一次
            GRANT_CACHE.remove(keyword);
            RedisUtil.del(REDIS_GRANT_PREFIX + md5(keyword));
            return post(withGrant(req, grantFor(keyword)));
        }
    }

    private static Map<String, Object> withGrant(Map<String, Object> req, String grant) {
        Map<String, Object> copy = new LinkedHashMap<>(req);
        copy.put("search_grant", grant);
        return copy;
    }

    /* ===================== 海报 ===================== */

    /**
     * 按片名找海报：main 源优先片名完全一致，退而取第一条；不行再试 backup 源。
     * 供 hot_video 海报刷新 / user_recommend 推荐海报共用。找不到返回 ""。
     */
    public static String findPoster(String title) throws Exception {
        if (title == null || title.isBlank()) return "";
        for (String source : new String[]{"main", "backup"}) {
            JsonNode result = search(title, source, 1);
            JsonNode list = result.path("list");
            if (!list.isArray() || list.isEmpty()) continue;
            // 优先片名完全一致的
            for (JsonNode vod : list) {
                if (title.equals(vod.path("vod_name").asText(""))) {
                    String pic = normalizePic(vod.path("vod_pic").asText(""));
                    if (!pic.isEmpty()) return pic;
                }
            }
            String pic = normalizePic(list.get(0).path("vod_pic").asText(""));
            if (!pic.isEmpty()) return pic;
        }
        // 全名搜不到 → 去掉空格再搜（AI 常写"黑袍纠察队 第二季"，上游片名是"黑袍纠察队第二季"）
        String compact = title.replaceAll("\\s+", "");
        if (!compact.equals(title) && !compact.isEmpty()) return findPoster(compact);
        return "";
    }

    /* ===================== 线路/选集解析 ===================== */

    /** vod_play_from + vod_play_url -> [{platform, episodes:[{name,url}]}]（对应 parse_play_platforms） */
    public static List<Map<String, Object>> parsePlatforms(JsonNode video) {
        String fromText = video.path("vod_play_from").asText("");
        String urlText = video.path("vod_play_url").asText("");
        String separator = fromText.contains(",") ? "," : "$$$";
        String[] platforms = fromText.isEmpty() ? new String[]{""} : fromText.split(java.util.regex.Pattern.quote(separator), -1);
        String[] groups = urlText.split(java.util.regex.Pattern.quote(separator), -1);

        List<Map<String, Object>> result = new ArrayList<>();
        for (int i = 0; i < platforms.length; i++) {
            String platform = platforms[i].trim();
            String group = i < groups.length ? groups[i] : "";
            List<Map<String, String>> episodes = new ArrayList<>();
            for (String rawPart : group.split("#")) {
                String part = rawPart.trim();
                if (part.isEmpty()) continue;
                String name, url;
                int dollar = part.indexOf('$');
                if (dollar >= 0) {
                    name = part.substring(0, dollar).trim();
                    url = part.substring(dollar + 1).trim();
                } else {
                    name = String.valueOf(episodes.size() + 1);
                    url = part;
                }
                if (!url.isEmpty()) {
                    if (name.isEmpty()) name = String.valueOf(episodes.size() + 1);
                    episodes.add(Map.of("name", name, "url", url));
                }
            }
            if (!episodes.isEmpty()) {
                result.add(Map.of("platform", platform, "episodes", episodes));
            }
        }
        return result;
    }

    /** 封面补全：// 开头补 https:，/ 开头补上游域名 */
    public static String normalizePic(String pic) {
        if (pic == null || pic.isBlank()) return "";
        pic = pic.trim();
        if (pic.startsWith("//")) return "https:" + pic;
        if (pic.startsWith("/")) return ORIGIN + pic;
        return pic;
    }

    /* ===================== 播放地址生成 ===================== */

    /**
     * 播放方式分类（对应 server.py 的 episode_kind）：
     *   hls  = m3u8（jsyun/jsm3u8 平台即使无后缀也按 hls）→ hls.js 播
     *   file = mp4/flv 直连文件 → video 标签直接播
     *   page = 大平台官网页 → v2 令牌解析播放器 iframe
     */
    public static String episodeKind(String url, String platform) {
        String path = (url == null ? "" : url).toLowerCase().split("\\?")[0].split("#")[0];
        if (path.endsWith(".m3u8")) return "hls";
        if (path.endsWith(".mp4") || path.endsWith(".flv")) return "file";
        String p = platform == null ? "" : platform.toLowerCase();
        if (DIRECT.contains(p)) return "hls";
        return "page";
    }

    /** 按平台/来源生成可播放地址（对应 build_play_url） */
    public static String buildPlayUrl(String episodeUrl, String platform, String source) throws Exception {
        if (episodeUrl == null || episodeUrl.isBlank()) return "";
        episodeUrl = episodeUrl.trim();
        String p = platform == null ? "" : platform.toLowerCase();

        if ("backup".equals(source)) {
            boolean isM3u8 = p.contains("m3u8") || episodeUrl.toLowerCase().split("\\?")[0].endsWith(".m3u8");
            String host = episodeUrl.split("//", 2)[episodeUrl.contains("//") ? 1 : 0].split("/", 2)[0].toLowerCase();
            if (isM3u8) {
                for (String h : DYTT_HOSTS) {
                    if (host.equals(h) || host.endsWith("." + h)) return DYTT_PLAY_BASE + episodeUrl;
                }
                if (episodeUrl.contains("jiexi.apivideo.bfmzdx.cn")) return JIEJI_PLAY_BASE + episodeUrl;
            }
            return episodeUrl;
        }

        if (DIRECT.contains(p)) return episodeUrl;
        long ts = System.currentTimeMillis();
        if (MAIN_ENCRYPTED.contains(p)) {
            return PLAYER_BASE + "v2." + XbyCrypto.encryptPlayToken(episodeUrl) + "&v=" + ts;
        }
        return PLAYER_BASE + episodeUrl + "&v=" + ts;
    }

    /** 把上游原始 vod 节点整理成前端友好结构（含线路/选集） */
    public static ObjectNode normalizeVideo(JsonNode vod, String source) {
        ObjectNode out = MAPPER.createObjectNode();
        out.put("source", source);
        out.put("name", vod.path("vod_name").asText(""));
        out.put("year", vod.path("vod_year").asText(""));
        out.put("remarks", vod.path("vod_remarks").asText(""));
        out.put("class", vod.path("vod_class").asText(""));
        out.put("typeName", vod.path("type_name").asText(""));   // 上游分类名（国产剧/动作片…），入库映射用
        out.put("area", vod.path("vod_area").asText(""));
        out.put("actor", vod.path("vod_actor").asText(""));
        out.put("director", vod.path("vod_director").asText(""));
        out.put("score", vod.path("vod_score").asText(""));
        out.put("blurb", vod.path("vod_blurb").asText(""));
        out.put("cover", normalizePic(vod.path("vod_pic").asText("")));
        out.set("platforms", MAPPER.valueToTree(parsePlatforms(vod)));
        return out;
    }
}
