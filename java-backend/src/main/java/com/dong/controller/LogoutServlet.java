package com.dong.controller;

import com.dong.common.Result;
import com.dong.util.JsonUtil;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;

/**
 * Controller 层：退出登录 GET /api/logout（销毁 Session + 清 Cookie）
 */
@WebServlet("/api/logout")
public class LogoutServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        HttpSession session = req.getSession(false);
        if (session != null) {
            session.invalidate(); // 触发 OnlineCountListener 的 sessionDestroyed
        }
        // 清掉“记住昵称”Cookie（maxAge=0 立即过期）
        Cookie cookie = new Cookie("rememberNickname", "");
        cookie.setMaxAge(0);
        cookie.setPath("/");
        resp.addCookie(cookie);
        // 清掉“记住我”令牌：否则 AutoLoginFilter 会把刚退出的用户又自动登回来
        Cookie remember = new Cookie("rememberMe", "");
        remember.setMaxAge(0);
        remember.setPath("/");
        remember.setHttpOnly(true);
        resp.addCookie(remember);
        JsonUtil.writeJson(resp, Result.ok());
    }
}
