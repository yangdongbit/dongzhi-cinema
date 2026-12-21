package com.dong.controller;

import com.dong.common.Result;
import com.dong.config.QqConfig;
import com.dong.util.JsonUtil;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;

/**
 * Controller 层：获取 QQ 扫码页地址 GET /api/qq/login
 *
 * 前端拿到 data.loginUrl 后 window.location.href 跳过去，
 * 用户在心月互联页面用手机 QQ 扫码确认。
 */
@WebServlet("/api/qq/login")
public class QqLoginServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        if (QqConfig.token().isBlank() || QqConfig.token().startsWith("在这里")) {
            JsonUtil.writeJson(resp, Result.fail("QQ 登录未配置：请在 qq.properties 里填写心月互联 token"));
            return;
        }
        JsonUtil.writeJson(resp, Result.ok(Map.of("loginUrl", QqConfig.buildLoginUrl())));
    }
}
