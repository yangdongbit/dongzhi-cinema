package com.dong.controller;

import com.dong.common.Result;
import com.dong.config.AiConfig;
import com.dong.entity.User;
import com.dong.service.RecommendService;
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
import java.util.Map;

/**
 * 个性化推荐接口（首页展示；需登录，LoginFilter 拦截 /api/recommend/*）：
 *   GET  /api/recommend/list            —— 我的推荐（固定 6 条；距上次生成 ≥30 分钟自动后台刷新，
 *                                          返回 refreshing / nextRefreshIn 供前端展示与轮询）
 *   GET  /api/recommend/status          —— 轻量状态 {batchNo, refreshing, nextRefreshIn}（前端轮询用）
 *   POST /api/recommend/generate        —— 手动换一批（同步调 Agent + 落库前补齐封面，固定 6 条）
 *   POST /api/recommend/dislike         —— 不感兴趣（软删除 + Redis 黑名单）：body {"id":123}
 *   GET  /api/recommend/poster/*        —— 海报兜底补齐（正常流程落库前已补齐）
 */
@WebServlet("/api/recommend/*")
public class RecommendServlet extends HttpServlet {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 从 Session 取当前登录用户（LoginFilter 已保证非空，兜底一次） */
    private User currentUser(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        return session == null ? null : (User) session.getAttribute("loginUser");
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        User user = currentUser(req);
        if (user == null) { JsonUtil.writeJson(resp, Result.unauthorized("未登录")); return; }

        String path = req.getPathInfo() == null ? "" : req.getPathInfo();
        try {
            switch (path) {
                case "/list" -> {
                    int limit = 20;
                    try { limit = Integer.parseInt(req.getParameter("limit")); } catch (Exception ignore) {}
                    JsonUtil.writeJson(resp, Result.ok(RecommendService.list(user.getId(), limit)));
                }
                // 轻量状态：前端首页轮询自动刷新进度用（不查列表，毫秒级）
                case "/status" -> {
                    String batchNo = RecommendService.latestBatch(user.getId());
                    Map<String, Object> st = new HashMap<>();
                    st.put("batchNo", batchNo == null ? "" : batchNo);
                    if (batchNo != null && RecommendService.dueForRefresh(user.getId())) {
                        RecommendService.generateAsync(user.getId());
                    }
                    st.put("refreshing", RecommendService.isGenerating(user.getId()));
                    long last = RecommendService.lastGeneratedAt(user.getId());
                    st.put("nextRefreshIn", last == 0 ? 0
                            : Math.max(0, RecommendService.REFRESH_INTERVAL_MS - (System.currentTimeMillis() - last)) / 1000);
                    JsonUtil.writeJson(resp, Result.ok(st));
                }
                // 触发补海报（异步）：立即返回 {pending, running}，前端轮询 status
                case "/poster/refresh" -> {
                    String batchNo = RecommendService.latestBatch(user.getId());
                    if (batchNo == null) { JsonUtil.writeJson(resp, Result.fail("还没有推荐，先生成一批")); return; }
                    JsonUtil.writeJson(resp, Result.ok(RecommendService.triggerPosterRefresh(user.getId(), batchNo)));
                }
                // 补海报进度：{batchNo, pending, running}，pending=0 表示全齐
                case "/poster/status" -> {
                    String batchNo = RecommendService.latestBatch(user.getId());
                    if (batchNo == null) { JsonUtil.writeJson(resp, Result.fail("还没有推荐")); return; }
                    JsonUtil.writeJson(resp, Result.ok(RecommendService.posterStatus(user.getId(), batchNo)));
                }
                default -> JsonUtil.writeJson(resp, Result.fail("接口不存在：" + path));
            }
        } catch (Exception e) {
            e.printStackTrace();
            JsonUtil.writeJson(resp, Result.fail("查询推荐失败：" + e.getMessage()));
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        User user = currentUser(req);
        if (user == null) { JsonUtil.writeJson(resp, Result.unauthorized("未登录")); return; }

        String path = req.getPathInfo() == null ? "" : req.getPathInfo();
        try {
            switch (path) {
                case "/generate" -> {
                    if (!AiConfig.ready()) {
                        JsonUtil.writeJson(resp, Result.fail("AI 未配置：请在 ai.properties 填写 ai.apiKey 后重启 Tomcat"));
                        return;
                    }
                    // 手动换一批：固定 6 条；先补齐封面再落库，旧批次转存 Redis 后物理删除。
                    // 调大模型 + 上游搜海报耗时约半分钟到两分钟（前端给加载态）
                    JsonUtil.writeJson(resp, Result.ok(
                            RecommendService.generate(user.getId(), RecommendService.FIXED_COUNT)));
                }
                case "/dislike" -> {
                    JsonNode body = MAPPER.readTree(req.getInputStream());
                    long id = body.path("id").asLong(0);
                    if (id <= 0) { JsonUtil.writeJson(resp, Result.fail("缺少参数 id")); return; }
                    boolean ok = RecommendService.dislike(user.getId(), id);
                    if (!ok) { JsonUtil.writeJson(resp, Result.fail("记录不存在或已删除")); return; }
                    Map<String, Object> data = new HashMap<>();
                    data.put("deleted", 1);
                    JsonUtil.writeJson(resp, Result.ok(data));
                }
                default -> JsonUtil.writeJson(resp, Result.fail("接口不存在：" + path));
            }
        } catch (Exception e) {
            e.printStackTrace();
            JsonUtil.writeJson(resp, Result.fail("推荐操作失败：" + e.getMessage()));
        }
    }
}