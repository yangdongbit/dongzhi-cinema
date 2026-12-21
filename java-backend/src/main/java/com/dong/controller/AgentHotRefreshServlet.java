package com.dong.controller;

import com.dong.common.Result;
import com.dong.config.AiConfig;
import com.dong.service.HotVideoService;
import com.dong.util.JsonUtil;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * 刷新热门榜单 GET/POST /api/agent/hot/refresh
 * 让 AI Agent 重新生成热门电影/电视剧，并写入 hot_video 表（唯一索引去重）。
 *
 * 参数：type = all(默认)/movie/tv，count = 1~20（默认 12）
 * 生成需要几秒到几十秒（大模型响应），刷新成功后前端再调 /api/hot/list 秒读。
 */
@WebServlet("/api/agent/hot/refresh")
public class AgentHotRefreshServlet extends HttpServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String type = req.getParameter("type");
        if (type == null || !(type.equals("movie") || type.equals("tv"))) {
            type = "all";
        }
        int count = 12;
        try {
            count = Integer.parseInt(req.getParameter("count"));
        } catch (NumberFormatException ignored) { }
        count = Math.max(1, Math.min(20, count));

        if (!AiConfig.ready()) {
            JsonUtil.writeJson(resp, Result.fail("AI 未配置：请在 ai.properties 填写 ai.apiKey 后重启 Tomcat"));
            return;
        }

        try {
            int saved = HotVideoService.refresh(type, count);
            Map<String, Object> data = new HashMap<>();
            data.put("saved", saved);
            data.put("type", type);
            data.put("model", AiConfig.model());
            JsonUtil.writeJson(resp, Result.ok(data));
        } catch (Exception e) {
            e.printStackTrace();
            JsonUtil.writeJson(resp, Result.fail("榜单刷新失败：" + e.getMessage()));
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        doGet(req, resp);
    }
}
