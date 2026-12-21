package com.dong.controller;

import com.dong.common.Result;
import com.dong.entity.User;
import com.dong.service.UserService;
import com.dong.util.JsonUtil;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;

/**
 * Controller 层：获取当前登录用户 GET /api/user/info
 * 该路径被 LoginFilter 保护，未登录的请求到不了这里（直接 401）
 * 每次以数据库最新资料为准，并刷新 Session 缓存
 */
@WebServlet("/api/user/info")
public class UserInfoServlet extends HttpServlet {
    private final UserService userService = new UserService();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        // getSession(false)：只取已有 Session，绝不新建。
        // 否则前端每次轮询 /user/info 都会给未登录访客造一个 30 分钟 Session，
        // OnlineCountListener 疯狂刷"Session 创建"日志，在线人数也虚高。
        HttpSession session = req.getSession(false);
        if (session == null || session.getAttribute("loginUser") == null) {
            JsonUtil.writeJson(resp, Result.unauthorized("未登录"));
            return;
        }
        User cached = (User) session.getAttribute("loginUser");
        try {
            User fresh = userService.getById(cached.getId());
            if (fresh == null || (fresh.getStatus() != null && fresh.getStatus() == 0)) {
                session.invalidate(); // 用户被删/被禁用，登录态作废
                JsonUtil.writeJson(resp, Result.unauthorized("账号不可用，请重新登录"));
                return;
            }
            session.setAttribute("loginUser", fresh);
            JsonUtil.writeJson(resp, Result.ok(fresh));
        } catch (Exception e) {
            // 数据库暂时不可用时退回 Session 缓存，保证登录态不闪断
            JsonUtil.writeJson(resp, Result.ok(cached));
        }
    }
}
