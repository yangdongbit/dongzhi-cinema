package com.dong.controller;

import com.dong.common.Result;
import com.dong.entity.User;
import com.dong.entity.WatchHistory;
import com.dong.service.WatchHistoryService;
import com.dong.util.JsonUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 观看历史接口（需登录，LoginFilter 拦截 /api/history/*）：
 *   GET  /api/history/list?limit=50  —— 我的最近观看（JOIN 影片信息，时间倒序）
 *   POST /api/history/delete         —— 软删除：body {"id":123} 删一条；{"all":true} 清空
 *
 * 记录入口不在这：播放成功上报 /api/video/save 时，登录用户自动联动记历史。
 */
@WebServlet("/api/history/*")
public class HistoryServlet extends HttpServlet {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 从 Session 取当前登录用户（LoginFilter 已保证非空，这里再兜底一次） */
    private User currentUser(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        return session == null ? null : (User) session.getAttribute("loginUser");
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        User user = currentUser(req);
        if (user == null) { JsonUtil.writeJson(resp, Result.unauthorized("未登录")); return; }

        String path = req.getPathInfo() == null ? "" : req.getPathInfo();
        if (!"/list".equals(path)) {
            JsonUtil.writeJson(resp, Result.fail("接口不存在：" + path));
            return;
        }
        try {
            int limit = 50;
            try { limit = Integer.parseInt(req.getParameter("limit")); } catch (Exception ignore) {}
            List<WatchHistory> list = WatchHistoryService.list(user.getId(), limit);
            Map<String, Object> data = new HashMap<>();
            data.put("total", list.size());
            data.put("list", list);
            JsonUtil.writeJson(resp, Result.ok(data));
        } catch (Exception e) {
            e.printStackTrace();
            JsonUtil.writeJson(resp, Result.fail("查询观看历史失败：" + e.getMessage()));
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        User user = currentUser(req);
        if (user == null) { JsonUtil.writeJson(resp, Result.unauthorized("未登录")); return; }

        String path = req.getPathInfo() == null ? "" : req.getPathInfo();
        if (!"/delete".equals(path)) {
            JsonUtil.writeJson(resp, Result.fail("接口不存在：" + path));
            return;
        }
        try {
            JsonNode body = MAPPER.readTree(req.getInputStream());
            Map<String, Object> data = new HashMap<>();
            if (body.path("all").asBoolean(false)) {
                // 一键清空（全部软删除）
                data.put("deleted", WatchHistoryService.clear(user.getId()));
            } else {
                long id = body.path("id").asLong(0);
                if (id <= 0) { JsonUtil.writeJson(resp, Result.fail("缺少参数 id")); return; }
                boolean ok = WatchHistoryService.delete(user.getId(), id);
                if (!ok) { JsonUtil.writeJson(resp, Result.fail("记录不存在或已删除")); return; }
                data.put("deleted", 1);
            }
            JsonUtil.writeJson(resp, Result.ok(data));
        } catch (Exception e) {
            e.printStackTrace();
            JsonUtil.writeJson(resp, Result.fail("删除观看历史失败：" + e.getMessage()));
        }
    }
}