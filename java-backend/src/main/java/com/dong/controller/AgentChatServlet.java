package com.dong.controller;

import com.dong.common.Result;
import com.dong.service.AgentService;
import com.dong.util.JsonUtil;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;

/**
 * AI Agent 通用对话接口 POST /api/agent/chat
 * 请求体 JSON：{ "message": "帮我推荐几部悬疑片" }
 * 返回 data：{ "reply": "..." }
 *
 * 这是给后续功能留的扩展入口（推荐、剧情问答等），
 * 人设固定为「冬至放映厅」影视助手。
 */
@WebServlet("/api/agent/chat")
public class AgentChatServlet extends HttpServlet {

    private static final String SYSTEM_PROMPT = """
            你是影视网站「冬至放映厅」的 AI 助手，擅长电影、电视剧推荐与影视知识问答。
            回答用简体中文，简洁友好，不超过 300 字；与影视无关的问题礼貌拒绝。""";

    @Override
    @SuppressWarnings("unchecked")
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        Map<String, Object> body;
        try {
            body = JsonUtil.readBody(req, Map.class);
        } catch (Exception e) {
            JsonUtil.writeJson(resp, Result.fail("请求体必须是 JSON：{\"message\":\"...\"}"));
            return;
        }
        String message = body.get("message") == null ? "" : body.get("message").toString().trim();
        if (message.isBlank()) {
            JsonUtil.writeJson(resp, Result.fail("message 不能为空"));
            return;
        }
        try {
            String reply = AgentService.chat(SYSTEM_PROMPT, message);
            JsonUtil.writeJson(resp, Result.ok(Map.of("reply", reply)));
        } catch (IllegalStateException e) {
            JsonUtil.writeJson(resp, Result.fail(e.getMessage())); // key 未配置
        } catch (Exception e) {
            e.printStackTrace();
            JsonUtil.writeJson(resp, Result.fail("AI 请求失败：" + e.getMessage()));
        }
    }
}
