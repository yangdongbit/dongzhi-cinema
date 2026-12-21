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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 热门榜单查询 GET /api/hot/list（读 hot_video 表，毫秒级）
 *
 * 参数：
 *   category = 电影/电视剧/动漫/综艺/纪录片，缺省查全部
 *   limit    = 条数，默认 12，1~50
 *
 * 表为空时会自动触发一次 AI 生成（首次冷启动会慢），之后都是直接查库。
 * 无需登录，游客也能看。
 */
@WebServlet("/api/hot/list")
public class HotListServlet extends HttpServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String category = req.getParameter("category");
        int limit = 12;
        try {
            limit = Integer.parseInt(req.getParameter("limit"));
        } catch (NumberFormatException ignored) { }
        limit = Math.max(1, Math.min(50, limit));

        try {
            List<HotVideo> list = HotVideoService.list(category, limit);
            Map<String, Object> data = new HashMap<>();
            data.put("category", category == null ? "all" : category);
            data.put("count", list.size());
            data.put("list", list);
            JsonUtil.writeJson(resp, Result.ok(data));
        } catch (Exception e) {
            e.printStackTrace();
            JsonUtil.writeJson(resp, Result.fail("热门榜单查询失败：" + e.getMessage()));
        }
    }
}
