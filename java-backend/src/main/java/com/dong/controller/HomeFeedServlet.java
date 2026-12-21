package com.dong.controller;

import com.dong.common.Result;
import com.dong.entity.HotVideo;
import com.dong.service.HotVideoService;
import com.dong.util.JsonUtil;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 首页聚合接口 GET /api/home/feed?limit=12&random=1
 *
 * random=1（首页热门推荐）：每次请求都从全库随机抽 limit 部，刷新页面/换一批结果都不同；
 * 分类条改用全库真实统计（不是抽样统计）。不传 random 则保持原有按 sort 排序（分类页用）。
 *
 * 一次返回渲染首页需要的全部数据（直接查 hot_video 表，毫秒级，不调 AI）：
 * {
 *   total: 12,
 *   categories: [ { name: "电影", count: 7 }, ... ],   // 真实分类统计，前端画分类条
 *   list: [ { id, title, category, year, rating, reason, poster } ]
 * }
 *
 * 播放：前端点卡片时按片名调 /api/video/search 拿线路和剧集地址，
 * 再打开 /player 播放页（搜索有缓存，同片第二次点是秒开）。
 */
@WebServlet("/api/home/feed")
public class HomeFeedServlet extends HttpServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        int limit = 24;
        try { limit = Integer.parseInt(req.getParameter("limit")); } catch (NumberFormatException ignored) { }
        limit = Math.max(1, Math.min(50, limit));

        boolean random = "1".equals(req.getParameter("random")) || "true".equals(req.getParameter("random"));

        try {
            // random=1：全库随机抽 limit 部，每次请求都不一样；否则按 sort 取榜单前 limit 部
            List<HotVideo> all = random ? HotVideoService.listRandom(limit)
                                        : HotVideoService.list(null, limit);

            // 分类统计：随机模式用全库真实统计；普通模式按抽样出现顺序统计
            List<Map<String, Object>> categories;
            if (random) {
                categories = HotVideoService.categoryStats();
            } else {
                Map<String, Integer> counts = new LinkedHashMap<>();
                for (HotVideo v : all) {
                    counts.merge(v.getCategory(), 1, Integer::sum);
                }
                categories = new ArrayList<>();
                for (Map.Entry<String, Integer> e : counts.entrySet()) {
                    categories.add(Map.of("name", e.getKey(), "count", e.getValue()));
                }
            }

            // 影片列表（play 播放参数由前端点卡片时按片名搜索获取，保证能播）
            List<Map<String, Object>> list = new ArrayList<>();
            for (HotVideo v : all) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", v.getId());
                item.put("title", v.getTitle());
                item.put("category", v.getCategory());
                item.put("year", v.getYear());
                item.put("rating", v.getRating());
                item.put("reason", v.getReason());
                item.put("poster", v.getPoster());
                list.add(item);
            }

            // total：随机模式显示全库总数（分类条各数量之和），普通模式为本次返回条数
            int total = all.size();
            if (random) {
                total = 0;
                for (Map<String, Object> c : categories) total += ((Number) c.get("count")).intValue();
            }
            Map<String, Object> data = new HashMap<>();
            data.put("total", total);
            data.put("categories", categories);
            data.put("list", list);
            JsonUtil.writeJson(resp, Result.ok(data));
        } catch (Exception e) {
            e.printStackTrace();
            JsonUtil.writeJson(resp, Result.fail("首页数据获取失败：" + e.getMessage()));
        }
    }

}