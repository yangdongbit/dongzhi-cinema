package com.dong.service;

import com.dong.dao.HotVideoDao;
import com.dong.dao.UserRecommendDao;
import com.dong.dao.WatchHistoryDao;
import com.dong.entity.UserRecommend;
import com.dong.entity.WatchHistory;
import com.dong.util.RedisUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Service 层：用户个性化推荐（首页展示，固定 6 条，每 30 分钟自动刷新）
 *
 * 生成流程（先补齐封面再落库）：
 *   观看历史拼口味描述 -> 千问 Agent 出 6 部片 -> 逐条清洗
 *   -> 海报：库里同名影片直接复用；没有的调小北云搜索抓（每部约 5~10 秒，内存里补，不落库）
 *   -> 抓不到封面的片直接丢弃，让 AI 按缺口补推（最多 2 轮）；仍不足借旧批/库里有封面的片兜底
 *   -> 6 条全部就绪（全带封面）后一次性落库（新批次）
 *   -> 旧批次转存 Redis 缓存（recommend:archive:{uid}:{batch}，保留 7 天）后从 MySQL 物理删除。
 *
 * 自动刷新（每用户 30 分钟）：
 *   Redis 存 recommend:ts:{uid} = 上次生成完成时间戳；
 *   RecommendRefreshListener 定时器每分钟扫一遍有推荐记录的用户，到期就后台重新生成；
 *   前端 /list 时也顺带检查到期并异步触发（双保险）。Redis 不可用时用内存 Map 兜底。
 *
 * 「不感兴趣」：软删除 + Redis Set（recommend:dislike:{uid}）记片名，
 *   旧批次物理删除后黑名单仍在，Agent 下次生成不再推这部片（MySQL is_deleted=1 双兜底）。
 */
public class RecommendService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final UserRecommendDao DAO = new UserRecommendDao();
    private static final WatchHistoryDao HISTORY_DAO = new WatchHistoryDao();
    private static final HotVideoDao VIDEO_DAO = new HotVideoDao();
    private static final com.dong.dao.VideoCommentDao COMMENT_DAO = new com.dong.dao.VideoCommentDao();

    private static final DateTimeFormatter BATCH_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    /** 固定推荐条数（需求：每批 6 条） */
    public static final int FIXED_COUNT = 6;
    /** 自动刷新周期：30 分钟 */
    public static final long REFRESH_INTERVAL_MS = 30L * 60 * 1000;
    /** 旧批次在 Redis 里的保留时长：7 天 */
    private static final int ARCHIVE_TTL_SECONDS = 7 * 24 * 3600;

    /** 后台生成线程池：同一用户排队串行（单线程），不同用户最多 2 个并发调大模型 */
    private static final ExecutorService GEN_POOL = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "recommend-generate");
        t.setDaemon(true);
        return t;
    });
    /** 正在生成/排队的用户（防止定时器与前端重复触发） */
    private static final Set<Long> GENERATING = ConcurrentHashMap.newKeySet();
    /** 每用户上次生成完成时间戳（Redis 不可用时的内存兜底） */
    private static final Map<Long, Long> LAST_GEN_FALLBACK = new ConcurrentHashMap<>();
    /** 每用户上次生成失败时间戳（失败后 5 分钟内不重试，避免狂刷大模型） */
    private static final Map<Long, Long> LAST_FAIL = new ConcurrentHashMap<>();
    /** 单用户生成锁：保证同用户的批次替换串行 */
    private static final Map<Long, Object> USER_LOCKS = new ConcurrentHashMap<>();

    public static void shutdown() {
        GEN_POOL.shutdownNow();
    }

    /* ===================== 生成（先补海报，后落库，旧批次转 Redis） ===================== */

    /**
     * 为该用户生成一批新推荐（同步，调大模型+补海报，总耗时约半分钟到两分钟）。
     * count 参数保留兼容旧调用，但实际固定生成 6 条。
     * @return {batchNo, saved, list}
     */
    public static Map<String, Object> generate(long userId, int count) throws Exception {
        Object lock = USER_LOCKS.computeIfAbsent(userId, k -> new Object());
        synchronized (lock) {
            GENERATING.add(userId);   // 手动生成也置忙标记，定时器/轮询不会重复触发
            try {
                Map<String, Object> data = doGenerate(userId);
                markGenerated(userId);
                LAST_FAIL.remove(userId);
                return data;
            } catch (Exception e) {
                LAST_FAIL.put(userId, System.currentTimeMillis());
                throw e;
            } finally {
                GENERATING.remove(userId);
            }
        }
    }

    private static Map<String, Object> doGenerate(long userId) throws Exception {
        // 1. 观看历史 + 排除名单（已看过的 + 不感兴趣的：Redis 黑名单 ∪ MySQL 软删除）
        List<WatchHistory> history = HISTORY_DAO.listByUser(userId, 20);
        Set<String> exclude = new LinkedHashSet<>();
        StringBuilder desc = new StringBuilder();
        for (WatchHistory h : history) {
            if (h.getTitle() == null || h.getTitle().isBlank()) continue;
            exclude.add(h.getTitle());
            if (desc.length() > 0) desc.append("；");
            desc.append("《").append(h.getTitle()).append("》(").append(h.getCategory());
            if (h.getWatchCount() != null && h.getWatchCount() > 1) {
                desc.append(",看了").append(h.getWatchCount()).append("次");
            }
            desc.append(")");
        }
        exclude.addAll(dislikedTitles(userId));
        // 上一批推过的也排除，保证"换一批"真的换新片
        String prevBatch = DAO.latestBatch(userId);
        if (prevBatch != null) {
            for (UserRecommend old : DAO.listLatest(userId, prevBatch, FIXED_COUNT)) {
                exclude.add(old.getTitle());
            }
        }

        // 1.5 用户影评（评分+文字）+ 评论配图：口味最强信号，一起发给 AI
        String commentDesc = null;
        List<dev.langchain4j.data.image.Image> commentImages = new ArrayList<>();
        try {
            List<com.dong.entity.VideoComment> comments = COMMENT_DAO.listByUser(userId);
            StringBuilder cd = new StringBuilder();
            int used = 0;
            for (com.dong.entity.VideoComment c : comments) {
                if (used >= 10) break;                     // 最多取最近 10 条，控制 token
                String content = c.getContent() == null ? "" : c.getContent().trim();
                if (content.isEmpty()) continue;
                if (content.length() > 120) content = content.substring(0, 120) + "…";
                if (cd.length() > 0) cd.append("；");
                cd.append("《").append(c.getVideoTitle() == null ? "未知影片" : c.getVideoTitle()).append("》");
                if (c.getScore() != null) cd.append("打").append(c.getScore()).append("分");
                cd.append("：").append(content);
                used++;
                collectCommentImages(c.getImagesJson(), commentImages);
            }
            if (cd.length() > 0) {
                commentDesc = capText(cd.toString(), 1500);
                System.out.println("[Recommend] 用户 " + userId + " 携带 " + used + " 条影评、"
                        + commentImages.size() + " 张配图给 AI");
            }
        } catch (Exception e) {
            // 评论读取失败不影响推荐主流程
            System.err.println("[Recommend] 读取用户评论失败（忽略）：" + e.getMessage());
        }

        // 2. Agent 生成 + 解析（固定 6 条；带影评/配图，有图走千问 VL，失败自动回退纯文本）
        String json = AgentService.recommend(desc.toString(), commentDesc, commentImages,
                new ArrayList<>(exclude), FIXED_COUNT);
        JsonNode arr = MAPPER.readTree(json);
        if (!arr.isArray() || arr.isEmpty()) {
            throw new IllegalStateException("AI 返回推荐为空，请稍后重试");
        }

        // 3. 库里的影片索引（片名 -> 影片），推荐片已入库就带上 video_id/海报
        Map<String, com.dong.entity.HotVideo> byTitle = new HashMap<>();
        for (com.dong.entity.HotVideo v : VIDEO_DAO.listTop(null, 500)) {
            byTitle.put(v.getTitle(), v);
        }

        // 4. 逐条清洗，先攒在内存里（此时不落库）
        String batchNo = LocalDateTime.now().format(BATCH_FMT);
        List<UserRecommend> ready = parseItems(arr, userId, batchNo, exclude, byTitle);
        if (ready.isEmpty()) {
            throw new IllegalStateException("AI 返回内容无法解析出有效推荐");
        }
        // 5. 内存补封面（库里没有海报的调小北云搜；两轮重试）
        fillPostersInMemory(ready);

        // 5.5 抓不到封面的片直接丢弃：没封面的不展示，让 AI 按缺口补推（最多 2 轮，避免无限调大模型）
        for (int retry = 1; retry <= 2 && ready.size() < FIXED_COUNT; retry++) {
            int dropped = dropNoPoster(ready);
            int need = FIXED_COUNT - ready.size();
            if (need <= 0) break;
            System.out.println("[Recommend] 丢弃无封面 " + dropped + " 部，请 AI 补推 " + need + " 部（第 " + retry + " 轮）");
            String moreJson;
            try {
                moreJson = AgentService.recommend(desc.toString(), commentDesc, commentImages,
                        new ArrayList<>(exclude), need);
            } catch (Exception e) {
                System.err.println("[Recommend] AI 补推失败（保留已就绪推荐）：" + e.getMessage());
                break;
            }
            List<UserRecommend> extra = parseItems(MAPPER.readTree(moreJson), userId, batchNo, exclude, byTitle);
            if (extra.isEmpty()) break;               // AI 给不出新片，后面走兜底
            fillPostersInMemory(extra);
            dropNoPoster(extra);                      // 补推的同样要求有封面
            ready.addAll(extra);
        }
        dropNoPoster(ready);                          // 最终再清一遍，确保落库的全部带封面

        // 固定 6 条兜底：AI 补推后仍不足时，先借上一批「有封面且未拉黑」的片，再从库里热门片补位
        if (ready.size() < FIXED_COUNT) {
            Set<String> readyTitles = new LinkedHashSet<>();
            for (UserRecommend x : ready) readyTitles.add(x.getTitle());
            if (prevBatch != null) {
                Set<String> disliked = dislikedTitles(userId);
                for (UserRecommend old : DAO.listLatest(userId, prevBatch, FIXED_COUNT)) {
                    if (ready.size() >= FIXED_COUNT) break;
                    if (!hasPoster(old.getPoster())) continue;   // 旧批没封面的也不补
                    if (disliked.contains(old.getTitle()) || readyTitles.contains(old.getTitle())) continue;
                    old.setBatchNo(batchNo);
                    old.setSort(ready.size());
                    old.setId(null);
                    old.setCreatedAt(null);
                    old.setUpdatedAt(null);
                    ready.add(old);
                    readyTitles.add(old.getTitle());
                }
            }
            for (com.dong.entity.HotVideo v : byTitle.values()) {
                if (ready.size() >= FIXED_COUNT) break;
                if (!hasPoster(v.getPoster())) continue;         // 库里没封面的不补
                if (exclude.contains(v.getTitle()) || readyTitles.contains(v.getTitle())) continue;
                UserRecommend r = new UserRecommend();
                r.setUserId(userId);
                r.setTitle(v.getTitle());
                r.setCategory(v.getCategory());
                r.setYear(v.getYear());
                r.setRating(v.getRating());
                r.setReason(v.getReason() == null ? "" : v.getReason());
                r.setBatchNo(batchNo);
                r.setSort(ready.size());
                r.setVideoId(v.getId());
                r.setPoster(v.getPoster());
                ready.add(r);
                readyTitles.add(v.getTitle());
                exclude.add(v.getTitle());
            }
        }
        if (ready.size() > FIXED_COUNT) {
            ready = new ArrayList<>(ready.subList(0, FIXED_COUNT));
        }
        if (ready.isEmpty()) {
            throw new IllegalStateException("本批推荐均无法获取封面，请稍后重试");
        }

        // 6. 落库（新批次）
        int saved = 0;
        for (UserRecommend r : ready) {
            if (DAO.insert(r) > 0) saved++;
        }
        if (saved == 0) throw new IllegalStateException("推荐落库失败");

        // 7. 旧批次转存 Redis 缓存后从 MySQL 物理删除（Redis 写失败则保留库里旧行兜底，不丢数据）
        archiveOldBatches(userId, batchNo);

        Map<String, Object> data = new HashMap<>();
        data.put("batchNo", batchNo);
        data.put("saved", saved);
        data.put("list", DAO.listLatest(userId, batchNo, FIXED_COUNT));
        return data;
    }

    /** 解析 AI 返回的 JSON 数组：逐条清洗成推荐实体（批内去重、排除名单过滤、库内片直接带海报） */
    private static List<UserRecommend> parseItems(JsonNode arr, long userId, String batchNo,
                                                  Set<String> exclude,
                                                  Map<String, com.dong.entity.HotVideo> byTitle) {
        List<UserRecommend> out = new ArrayList<>();
        if (arr == null || !arr.isArray()) return out;
        for (JsonNode n : arr) {
            String title = n.path("title").asText("").trim();
            if (title.isEmpty() || title.length() > 100) continue;
            if (exclude.contains(title)) continue;               // AI 没听话推了排除片 → 丢弃
            exclude.add(title);                                  // 批内去重

            UserRecommend r = new UserRecommend();
            r.setUserId(userId);
            r.setTitle(title);
            r.setCategory(mapCategory(n.path("type").asText("")));
            int year = n.path("year").asInt(0);
            r.setYear(year >= 1900 && year <= 2100 ? year : null);
            r.setRating(HotVideoDao.toRating(n.hasNonNull("score") ? n.get("score").asText() : null));
            String reason = n.path("reason").asText("").trim();
            r.setReason(capText(reason, 250));
            r.setBatchNo(batchNo);
            r.setSort(out.size());
            com.dong.entity.HotVideo known = byTitle.get(title);
            if (known != null) {
                r.setVideoId(known.getId());
                r.setPoster(known.getPoster() == null ? "" : known.getPoster());
            } else {
                r.setVideoId(null);
                r.setPoster("");
            }
            out.add(r);
        }
        return out;
    }

    /** 有可展示的封面（非空且不是 null 字符串） */
    private static boolean hasPoster(String poster) {
        return poster != null && !poster.isBlank() && !"null".equalsIgnoreCase(poster.trim());
    }

    /** 丢弃没封面的片并重排 sort @return 丢弃条数 */
    private static int dropNoPoster(List<UserRecommend> list) {
        int before = list.size();
        list.removeIf(r -> !hasPoster(r.getPoster()));
        for (int i = 0; i < list.size(); i++) list.get(i).setSort(i);
        return before - list.size();
    }

    /** 截断到上限字符数：避免截在代理对（emoji 等）中间产生非法字符导致落库报错 */
    private static String capText(String s, int maxChars) {
        if (s == null) return "";
        if (s.length() <= maxChars) return s;
        int end = maxChars;
        if (Character.isHighSurrogate(s.charAt(end - 1))) end--;
        return s.substring(0, end);
    }

    /**
     * 内存补海报：空海报的片调上游搜索抓封面，最多两轮；仍失败的由调用方丢弃（没封面的不展示）。
     * 抓到的海报写 Redis 缓存（poster:title:{片名}，7 天）：30 分钟一轮的自动刷新里
     * 同一片再次被推荐时秒取缓存，不再反复打上游搜索接口。
     */
    private static void fillPostersInMemory(List<UserRecommend> ready) {
        for (int round = 1; round <= 2; round++) {
            boolean anyMissing = false;
            for (UserRecommend r : ready) {
                if (r.getPoster() != null && !r.getPoster().isBlank()) continue;
                anyMissing = true;
                String cacheKey = "poster:title:" + r.getTitle();
                String cached = RedisUtil.get(cacheKey);
                if (cached != null && !cached.isBlank()) {
                    r.setPoster(cached);
                    continue;
                }
                try {
                    String pic = XbyService.findPoster(r.getTitle());
                    if (!pic.isEmpty()) {
                        if (pic.length() > 500) pic = pic.substring(0, 500);
                        r.setPoster(pic);
                        RedisUtil.setex(cacheKey, ARCHIVE_TTL_SECONDS, pic);
                        System.out.println("[Recommend] 落库前补海报 OK 《" + r.getTitle() + "》");
                    }
                } catch (Exception e) {
                    System.err.println("[Recommend] 落库前补海报失败 《" + r.getTitle() + "》 round=" + round
                            + "：" + e.getMessage());
                }
            }
            if (!anyMissing) break;
        }
    }

    /** 每次推荐最多带 3 张评论配图（多模态 token 很贵，3 张够表达审美了） */
    private static final int MAX_AI_IMAGES = 3;
    /** 单图上限 2MB（base64 后约 2.7MB，防止请求体过大被网关拒） */
    private static final long MAX_AI_IMAGE_BYTES = 2L * 1024 * 1024;

    /**
     * 把评论 images JSON 里的相对路径解析成后端磁盘文件，读成 base64 Image 交给 AI。
     * 只认 /upload/comment/ 前缀（UploadUtil 再校验文件名防穿越），文件不存在/超大跳过。
     */
    private static void collectCommentImages(String imagesJson,
                                             List<dev.langchain4j.data.image.Image> out) {
        if (imagesJson == null || imagesJson.isBlank() || "null".equals(imagesJson)) return;
        try {
            List<String> paths = MAPPER.readValue(imagesJson,
                    new com.fasterxml.jackson.core.type.TypeReference<List<String>>() {});
            for (String p : paths) {
                if (out.size() >= MAX_AI_IMAGES) return;
                if (p == null || !p.startsWith(com.dong.util.UploadUtil.COMMENT_URL_PREFIX)) continue;
                String fileName = p.substring(com.dong.util.UploadUtil.COMMENT_URL_PREFIX.length());
                java.nio.file.Path file = com.dong.util.UploadUtil.resolveCommentImage(fileName);
                if (file == null) continue;
                try {
                    if (java.nio.file.Files.size(file) > MAX_AI_IMAGE_BYTES) continue;
                    String mime = java.nio.file.Files.probeContentType(file);
                    if (mime == null || !mime.startsWith("image/")) mime = "image/jpeg";
                    String base64 = java.util.Base64.getEncoder()
                            .encodeToString(java.nio.file.Files.readAllBytes(file));
                    out.add(dev.langchain4j.data.image.Image.builder()
                            .base64Data(base64).mimeType(mime).build());
                } catch (Exception e) {
                    System.err.println("[Recommend] 读评论配图失败（跳过）：" + file + " -> " + e.getMessage());
                }
            }
        } catch (Exception ignore) {
            // images JSON 坏数据：跳过配图，不影响文字评论
        }
    }

    /** 旧批次（不等于 keepBatch 的所有批次）：写 Redis 归档缓存 → 成功后物理删 MySQL */
    private static void archiveOldBatches(long userId, String keepBatch) {
        try {
            for (String old : DAO.allBatches(userId)) {
                if (old == null || old.equals(keepBatch)) continue;
                List<UserRecommend> rows = DAO.listBatchAll(userId, old);
                String key = "recommend:archive:" + userId + ":" + old;
                String json = MAPPER.writeValueAsString(rows);
                if (RedisUtil.setex(key, ARCHIVE_TTL_SECONDS, json)) {
                    int deleted = DAO.deleteBatch(userId, old);
                    System.out.println("[Recommend] 旧批次 " + old + " 已转存 Redis(" + key
                            + ", TTL 7天)，MySQL 删除 " + deleted + " 行");
                } else {
                    System.err.println("[Recommend] Redis 不可用，旧批次 " + old + " 暂留 MySQL（下轮生成再归档）");
                }
            }
        } catch (Exception e) {
            System.err.println("[Recommend] 归档旧批次失败（不影响新批次展示）：" + e.getMessage());
        }
    }

    /* ===================== 30 分钟自动刷新 ===================== */

    /** 记录生成完成时间：Redis 优先（重启不丢），内存兜底 */
    private static void markGenerated(long userId) {
        long now = System.currentTimeMillis();
        LAST_GEN_FALLBACK.put(userId, now);
        RedisUtil.set("recommend:ts:" + userId, String.valueOf(now));
    }

    /** 上次生成完成时间戳；从没生成过返回 0 */
    public static long lastGeneratedAt(long userId) {
        String s = RedisUtil.get("recommend:ts:" + userId);
        if (s != null) {
            try { return Long.parseLong(s); } catch (NumberFormatException ignore) { }
        }
        return LAST_GEN_FALLBACK.getOrDefault(userId, 0L);
    }

    /** 该用户当前是否有后台生成任务在跑 */
    public static boolean isGenerating(long userId) {
        return GENERATING.contains(userId);
    }

    /** 该用户是否到期该刷新（距上次生成 ≥30 分钟，且不在生成中、不在失败冷却期） */
    public static boolean dueForRefresh(long userId) {
        if (GENERATING.contains(userId)) return false;
        Long fail = LAST_FAIL.get(userId);
        if (fail != null && System.currentTimeMillis() - fail < 5L * 60 * 1000) return false;
        long last = lastGeneratedAt(userId);
        return last == 0 || System.currentTimeMillis() - last >= REFRESH_INTERVAL_MS;
    }

    /**
     * 异步触发一次生成（定时器 / 前端 list 双入口都走这里）。
     * @return true=已提交后台任务；false=正在生成或冷却期内，跳过
     */
    public static boolean generateAsync(long userId) {
        Long fail = LAST_FAIL.get(userId);
        if (fail != null && System.currentTimeMillis() - fail < 5L * 60 * 1000) return false;
        if (!GENERATING.add(userId)) return false;
        GEN_POOL.submit(() -> {
            try {
                generate(userId, FIXED_COUNT);
                System.out.println("[Recommend] 用户 " + userId + " 自动刷新完成");
            } catch (Exception e) {
                System.err.println("[Recommend] 用户 " + userId + " 自动生成失败：" + e.getMessage());
            } finally {
                // 兜底清理：generate() 若在进锁前异常，忙标记也不能永久卡住
                GENERATING.remove(userId);
            }
        });
        return true;
    }

    /** 定时器每分钟调用：扫描有推荐记录的用户，到期的逐个后台刷新 @return 本轮触发人数 */
    public static int refreshDueUsers() {
        int triggered = 0;
        try {
            for (long uid : DAO.allUsers()) {
                if (dueForRefresh(uid) && generateAsync(uid)) triggered++;
            }
        } catch (Exception e) {
            System.err.println("[Recommend] 定时扫描失败：" + e.getMessage());
        }
        return triggered;
    }

    /* ===================== 读取 / 不感兴趣 / 回填 ===================== */

    /**
     * 我的推荐列表（最新批次，固定 6 条）。
     * 顺带做到期检查：距上次生成 ≥30 分钟就后台异步刷新（本次仍返回旧批次，前端稍后轮询拿到新批次）。
     * @return {batchNo, total, list, refreshing, nextRefreshIn}
     */
    public static Map<String, Object> list(long userId, int limit) throws Exception {
        String batchNo = DAO.latestBatch(userId);
        List<UserRecommend> list = batchNo == null
                ? new ArrayList<>() : DAO.listLatest(userId, batchNo, FIXED_COUNT);
        // 历史遗留的无封面片不展示（新批次落库前已强制全有封面）
        list.removeIf(r -> !hasPoster(r.getPoster()));

        // 30 分钟到期 → 后台自动刷新（有旧批次才自动刷；从没生成过由用户点按钮触发首批）
        boolean refreshing = GENERATING.contains(userId);
        if (batchNo != null && (dueForRefresh(userId) || list.size() < FIXED_COUNT)) {
            // 不足 6 条（旧批次缺封面被过滤）也触发后台重新生成补齐
            refreshing = generateAsync(userId) || refreshing;
        }

        long last = lastGeneratedAt(userId);
        long nextIn = last == 0 ? 0 : Math.max(0, REFRESH_INTERVAL_MS - (System.currentTimeMillis() - last)) / 1000;

        Map<String, Object> data = new HashMap<>();
        data.put("batchNo", batchNo == null ? "" : batchNo);
        data.put("total", list.size());
        data.put("list", list);
        data.put("refreshing", refreshing);
        data.put("nextRefreshIn", nextIn);   // 距下次自动刷新还有多少秒
        return data;
    }

    /** 「不感兴趣」片名：Redis Set ∪ MySQL is_deleted=1（旧批次物理删后 Redis 仍记得） */
    public static Set<String> dislikedTitles(long userId) throws Exception {
        Set<String> set = new LinkedHashSet<>(DAO.dislikedTitles(userId));
        Set<String> fromRedis = RedisUtil.smembers("recommend:dislike:" + userId);
        if (fromRedis != null) set.addAll(fromRedis);
        return set;
    }

    /** 不感兴趣：软删除一条（只能删自己的）+ 片名进 Redis 黑名单（永久） */
    public static boolean dislike(long userId, long recommendId) throws Exception {
        boolean ok = DAO.softDelete(userId, recommendId);
        if (ok) {
            // 找到片名写 Redis 黑名单：旧批次之后被物理删除，黑名单不能跟着丢
            for (String batch : DAO.allBatches(userId)) {
                for (UserRecommend r : DAO.listBatchAll(userId, batch)) {
                    if (r.getId() != null && r.getId() == recommendId) {
                        RedisUtil.sadd("recommend:dislike:" + userId, r.getTitle());
                        return true;
                    }
                }
            }
        }
        return ok;
    }

    /** 播放入库后回填 video_id（VideoSaveServlet 联动调用，失败不影响播放） */
    public static int backfill(String title, long videoId) throws Exception {
        return DAO.backfillVideoId(title, videoId);
    }

    /* ===================== 海报补齐（落库后兜底，前端轮询接口仍可用） ===================== */

    private static final Set<String> POSTER_RUNNING = ConcurrentHashMap.newKeySet();

    /** 触发异步补海报（HTTP /poster/refresh 用）：立即返回当前进度 */
    public static Map<String, Object> triggerPosterRefresh(long userId, String batchNo) throws Exception {
        refreshPostersAsync(userId, batchNo);
        return posterStatus(userId, batchNo);
    }

    /** 该用户最新批次号（没有推荐过返回 null） */
    public static String latestBatch(long userId) throws Exception {
        return DAO.latestBatch(userId);
    }

    private static void refreshPostersAsync(long userId, String batchNo) {
        Thread t = new Thread(() -> {
            try {
                refreshPosters(userId, batchNo);
            } catch (Exception e) {
                System.err.println("[RecommendPoster] 后台补海报失败：" + e.getMessage());
            }
        }, "recommend-poster-" + batchNo);
        t.setDaemon(true);
        t.start();
    }

    /**
     * 补齐已落库批次里海报为空的推荐（正常流程落库前已补齐，这里是上游偶发失败的兜底）。
     */
    public static Map<String, Object> refreshPosters(long userId, String batchNo) throws Exception {
        String key = userId + "|" + batchNo;
        if (!POSTER_RUNNING.add(key)) {
            return posterStatus(userId, batchNo);
        }
        int updated = 0;
        List<String> missed = new ArrayList<>();
        try {
            for (UserRecommend r : DAO.listLatest(userId, batchNo, 50)) {
                if (r.getPoster() != null && !r.getPoster().isBlank()) continue;
                try {
                    String pic = XbyService.findPoster(r.getTitle());
                    if (pic.isEmpty()) { missed.add(r.getTitle()); continue; }
                    if (pic.length() > 500) pic = pic.substring(0, 500);
                    updated += DAO.updatePosterByTitle(r.getTitle(), pic);
                } catch (Exception e) {
                    System.err.println("[RecommendPoster] " + r.getTitle() + " 失败：" + e.getMessage());
                    missed.add(r.getTitle());
                }
            }
        } finally {
            POSTER_RUNNING.remove(key);
        }
        Map<String, Object> data = posterStatus(userId, batchNo);
        data.put("updated", updated);
        data.put("missed", missed);
        return data;
    }

    /** 该批次还有几条缺海报 / 是否正在后台补（前端轮询用） */
    public static Map<String, Object> posterStatus(long userId, String batchNo) throws Exception {
        int pending = 0;
        for (UserRecommend r : DAO.listLatest(userId, batchNo, 50)) {
            if (r.getPoster() == null || r.getPoster().isBlank()) pending++;
        }
        Map<String, Object> data = new HashMap<>();
        data.put("batchNo", batchNo);
        data.put("pending", pending);
        data.put("running", POSTER_RUNNING.contains(userId + "|" + batchNo));
        return data;
    }

    /** Agent 的 movie/tv 标记 -> 中文分类 */
    private static String mapCategory(String type) {
        return switch (type == null ? "" : type.toLowerCase()) {
            case "tv", "电视剧" -> "电视剧";
            case "anime", "动漫" -> "动漫";
            case "综艺" -> "综艺";
            case "纪录片" -> "纪录片";
            default -> "电影";
        };
    }
}
