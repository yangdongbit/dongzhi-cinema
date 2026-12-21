package com.dong.controller;

import com.dong.common.Result;
import com.dong.listener.OnlineCountListener;
import com.dong.util.JsonUtil;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Controller 层示例：健康检查接口 GET /api/ping
 */
@WebServlet("/api/ping")
public class PingServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        Map<String, Object> data = new HashMap<>();
        data.put("message", "pong! 后端正常运行");
        data.put("onlineCount", OnlineCountListener.getOnlineCount()); // 监听器统计的在线人数
        data.put("time", System.currentTimeMillis());
        JsonUtil.writeJson(resp, Result.ok(data));
    }
}
