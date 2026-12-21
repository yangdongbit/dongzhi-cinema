package com.dong.controller;

import com.dong.common.Result;
import com.dong.config.AiConfig;
import com.dong.service.AgentService;
import com.dong.util.JsonUtil;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * AI Agent 接口 GET /api/agent/hot
 * 用 LangChain4j 调千问大模型，返回热门电影/电视剧榜单
 *
 * 参数：
 *   type  = all(默认) / movie / tv
 *   count = 条数，默认 12，范围 1~20
 *
 * 返回 data：{ type, count, model, list:[{title,type,year,genre,score,reason}...] }
 * 无需登录（首页热门位游客也要能看）。
 */
@WebServlet("/api/agent/hot")
public class AgentHotServlet extends HttpServlet {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        // 1. 参数校验
        String type = req.getParameter("type");
        if (type == null || !(type.equals("movie") || type.equals("tv"))) {
            type = "all";
        }
        int count = 12;
        try {
            count = Integer.parseInt(req.getParameter("count"));
        } catch (NumberFormatException ignored) { }
        count = Math.max(1, Math.min(20, count));

        // 2. key 没配时给友好提示（而不是 500 堆栈）
        if (!AiConfig.ready()) {
            JsonUtil.writeJson(resp, Result.fail("AI 未配置：请在 ai.properties 填写 ai.apiKey 后重启 Tomcat"));
            return;
        }

        // 3. 调 Agent 拿榜单（带 10 分钟缓存），解析成 List 再统一 Result 包装
        try {
            String json = AgentService.hotVideos(type, count);
            List<?> list = MAPPER.readValue(json, List.class);
            if (list.isEmpty()) {
                JsonUtil.writeJson(resp, Result.fail("AI 返回内容为空，请稍后重试"));
                return;
            }
            Map<String, Object> data = new HashMap<>();
            data.put("type", type);
            data.put("count", list.size());
            data.put("model", AiConfig.model());
            data.put("list", list);
            JsonUtil.writeJson(resp, Result.ok(data));
        } catch (Exception e) {
            e.printStackTrace();
            JsonUtil.writeJson(resp, Result.fail("AI 请求失败：" + e.getMessage()));
        }
    }
}
