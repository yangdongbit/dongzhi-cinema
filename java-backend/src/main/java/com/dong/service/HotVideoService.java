package com.dong.service;

import com.dong.dao.HotVideoDao;
import com.dong.entity.HotVideo;
import com.dong.util.RedisUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Service 层：热门影视榜单（AI Agent 生成 + hot_video 表持久化）
 *
 * 流程：Agent 输出 JSON 榜单 -> 解析清洗 -> upsert 落库（唯一索引去重）
 * 读取：优先查库（快、稳定），库里没数据时自动让 Agent 生成一次。
 */
public class HotVideoService {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final HotVideoDao DAO = new HotVideoDao();

    /** 让 Agent 生成榜单并写入数据库，返回本次入库条数 */
    public static synchronized int refresh(String type, int count) throws Exception {
        // 1. Agent 生成（movie/tv/all）
        String json = AgentService.hotVideos(type, count);
        JsonNode arr = MAPPER.readTree(json);
        if (!arr.isArray() || arr.isEmpty()) {
            throw new IllegalStateException("AI 返回榜单为空，请稍后重试");
        }

        // 2. 解析清洗 + 逐条 upsert（重复片名靠唯一索引更新而不是重复插入）
        int saved = 0;
        int sort = 0;
        for (JsonNode n : arr) {
            String title = n.path("title").asText("").trim();
            if (title.isEmpty() || title.length() > 100) continue;   // 无名/超长丢弃

            HotVideo v = new HotVideo();
            v.setTitle(title);
            v.setCategory(mapCategory(n.path("type").asText("")));
            int year = n.path("year").asInt(0);
            v.setYear(year >= 1900 && year <= 2100 ? year : null);
            v.setRating(HotVideoDao.toRating(n.hasNonNull("score") ? n.get("score").asText() : null));
            String reason = n.path("reason").asText("").trim();
            v.setReason(reason.length() > 250 ? reason.substring(0, 250) : reason);
            v.setSort(sort++);                                       // 榜单顺序即排序权重
            DAO.upsert(v);
            saved++;
        }
        if (saved == 0) {
            throw new IllegalStateException("AI 返回内容无法解析出有效影片");
        }
        return saved;
    }

    /**
     * 读取热门榜单（给首页/分类页用）
     * @param category 中文分类（电影/电视剧…），空 = 全部
     * @param limit 条数
     * 库是空的就自动触发一次 Agent 生成（首次冷启动），失败则返回空列表由前端兜底。
     */
    public static List<HotVideo> list(String category, int limit) throws Exception {
        List<HotVideo> list = DAO.listTop(category, limit);
        if (list.isEmpty() && DAO.count() == 0) {
            try {
                refresh("all", 12);
                list = DAO.listTop(category, limit);
            } catch (Exception e) {
                System.err.println("[HotVideoService] 首次自动生成失败：" + e.getMessage());
                return new ArrayList<>();
            }
        }
        return list;
    }

    /**
     * 随机读取热门影片（首页热门推荐用）：每次请求都从全库随机抽 limit 部，结果都不一样。
     * 库是空的就自动触发一次 Agent 生成（首次冷启动），失败则返回空列表由前端兜底。
     */
    public static List<HotVideo> listRandom(int limit) throws Exception {
        List<HotVideo> list = DAO.listRandom(limit);
        if (list.isEmpty() && DAO.count() == 0) {
            try {
                refresh("all", 12);
                list = DAO.listRandom(limit);
            } catch (Exception e) {
                System.err.println("[HotVideoService] 首次自动生成失败：" + e.getMessage());
                return new ArrayList<>();
            }
        }
        return list;
    }

    /** 全库分类统计（随机推荐模式下分类条显示真实数量） */
    public static List<java.util.Map<String, Object>> categoryStats() throws SQLException {
        return DAO.countByCategory();
    }

    /**
     * 用户「真正播放成功」的影片入库（hot_video 表，前端开播时上报 /api/video/save）：
     *   按上游 type_name/vod_class 映射中文分类；海报/年份/评分/简介一并存；
     *   按片名去重，库里没有才插入，已存在只补空字段，不覆盖 AI 榜单数据；
     *   sort=1000+ 排在 AI 榜单后面。搜索本身不入库。
     * @return 该影片在 hot_video 里的 id（null = 没存成功），供观看历史关联
     */
    public static Long saveSearchResults(JsonNode list) {
        Long videoId = null;
        int i = 0;
        for (JsonNode n : list) {
            String title = n.path("name").asText("").trim();
            if (title.isEmpty() || title.length() > 100) continue;
            // 片名尾部的年份/版本后缀（如「南京照相馆2025」）规整掉，避免同片重复入库；
            // 「狂飙1998」这类名字本身带数字的短剧不在此列（后缀需与上游年份一致才去掉）
            String upYear = n.path("year").asText("").trim();
            if (!upYear.isEmpty() && title.endsWith(upYear) && title.length() > upYear.length()) {
                title = title.substring(0, title.length() - upYear.length()).trim();
            }
            // 只收有播放线路的（没线路的存了也播不了）
            if (!n.path("platforms").isArray() || n.path("platforms").isEmpty()) continue;

            // 缓存一份带播放线路的快照（7 天）：上游挂时本地兜底可直接播这些片
            RedisUtil.setex("xby:playinfo:" + title, 7 * 24 * 3600, n.toString());

            HotVideo v = new HotVideo();
            v.setTitle(title);
            v.setCategory(categoryFromUpstream(n.path("typeName").asText(""), n.path("class").asText("")));
            int year = n.path("year").asText("").trim().matches("\\d{4}")
                    ? Integer.parseInt(n.path("year").asText().trim()) : 0;
            v.setYear(year >= 1900 && year <= 2100 ? year : null);
            // 上游没有评分时常给 0.0，视为缺失存 NULL，避免首页显示 0 分
            java.math.BigDecimal rating = HotVideoDao.toRating(n.path("score").asText(""));
            v.setRating(rating != null && rating.signum() == 0 ? null : rating);
            String blurb = n.path("blurb").asText("").trim();
            v.setReason(blurb.length() > 250 ? blurb.substring(0, 250) : blurb);
            String cover = n.path("cover").asText("").trim();
            v.setPoster(cover.length() > 500 ? "" : cover);
            v.setSort(1000 + i++);
            try {
                videoId = DAO.insertOrUpdateSearch(v);
                break;   // 播放上报只有一部影片，拿到 id 即可
            } catch (Exception e) {
                System.err.println("[HotVideoService] 播放影片入库失败 " + title + "：" + e.getMessage());
            }
        }
        return videoId;
    }

    /** 上游分类名（国产剧/动作片/动漫…）-> 表里的中文分类 */
    static String categoryFromUpstream(String typeName, String vodClass) {
        String t = (typeName == null ? "" : typeName) + " " + (vodClass == null ? "" : vodClass);
        if (t.contains("动漫") || t.contains("动画")) return "动漫";
        if (t.contains("综艺")) return "综艺";
        if (t.contains("纪录")) return "纪录片";
        if (t.contains("短剧")) return "短剧";
        if (t.contains("剧") || t.contains("连续")) return "电视剧";
        return "电影";
    }

    /** Agent 的 movie/tv 标记 -> 表里的中文分类 */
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
