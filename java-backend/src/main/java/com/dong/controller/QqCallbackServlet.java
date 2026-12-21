package com.dong.controller;

import com.dong.common.Result;
import com.dong.config.QqConfig;
import com.dong.entity.User;
import com.dong.service.QqAuthService;
import com.dong.service.UserService;
import com.dong.util.JsonUtil;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * Controller 层：QQ 扫码回调 GET /qq/callback?code=xxx
 *
 * 完整流程（MVC）：
 *   心月互联扫码成功 → 302 到本接口带一次性 code
 *   → QqAuthService 用 code 换 QQ 用户信息（openid/昵称/头像）
 *   → UserService 按 openid 查找/注册用户（MySQL）
 *   → Session 保存登录态 + Cookie 记住昵称
 *   → 302 跳回前端登录页（?qq=ok / ?qq=fail）
 *
 * ⚠️ 本接口的完整地址必须与心月互联后台登记的回调地址一致。
 */
@WebServlet("/qq/callback")
public class QqCallbackServlet extends HttpServlet {
    private final QqAuthService qqAuthService = new QqAuthService();
    private final UserService userService = new UserService();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String code = req.getParameter("code");
        String front = QqConfig.frontendUrl();
        String sep = front.contains("?") ? "&" : "?";

        if (code == null || code.isBlank()) {
            resp.sendRedirect(front + sep + "qq=fail&msg=" + enc("缺少授权码code"));
            return;
        }

        try {
            // ① code 换 QQ 用户信息（code 一次性，用过即作废）
            User qqUser = qqAuthService.fetchQqUser(code);
            if (qqUser == null) {
                resp.sendRedirect(front + sep + "qq=fail&msg=" + enc("授权码无效或已过期，请重新扫码"));
                return;
            }

            // ② 按 openid 查找/注册用户（首次扫码自动注册）
            User user = userService.loginByQq(qqUser.getOpenid(), qqUser.getNickname(),
                    qqUser.getAvatar(), qqUser.getGender(), qqUser.getQqNumber());
            if (user == null) {
                resp.sendRedirect(front + sep + "qq=fail&msg=" + enc("该账号已被禁用"));
                return;
            }

            // ③ Session：保存登录态（服务端会话，LoginFilter 靠它放行）
            HttpSession session = req.getSession();
            session.setAttribute("loginUser", user);

            // ③.1 关键：Tomcat 默认发的 JSESSIONID 的 Path 是 /java_backend_war，
            //      而前端走 Vite 代理的路径是 /java/**，浏览器按路径匹配不会带上它 → 401。
            //      这里补发一个 Path=/ 的同值 Cookie（Cookie 不区分端口，5173 也能带），
            //      经代理转发后 Tomcat 仍能按这个 ID 找到同一个 Session。
            Cookie sessionCookie = new Cookie("JSESSIONID", session.getId());
            sessionCookie.setPath("/");
            sessionCookie.setHttpOnly(true);
            resp.addCookie(sessionCookie);

            // ④ Cookie：记住昵称 7 天（客户端状态，考核要求演示）
            Cookie cookie = new Cookie("rememberNickname",
                    URLEncoder.encode(user.getNickname(), StandardCharsets.UTF_8));
            cookie.setMaxAge(7 * 24 * 3600);
            cookie.setPath("/"); // 根路径，前端 5173 也能读到
            resp.addCookie(cookie);

            // ④.1 Cookie：记住我令牌 7 天（HMAC 签名防伪造）
            //      Session 过期/关浏览器/后端重启后，AutoLoginFilter 凭它自动恢复登录
            Cookie remember = new Cookie("rememberMe",
                    com.dong.util.RememberToken.issue(user.getId()));
            remember.setMaxAge(com.dong.util.RememberToken.MAX_AGE_SECONDS);
            remember.setPath("/");
            remember.setHttpOnly(true);
            resp.addCookie(remember);

            // ⑤ 跳回前端登录页，前端检测 ?qq=ok 后刷新登录态并进首页
            resp.sendRedirect(front + sep + "qq=ok");
        } catch (Exception e) {
            e.printStackTrace();
            resp.sendRedirect(front + sep + "qq=fail&msg=" + enc("登录失败：" + e.getMessage()));
        }
    }

    private String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }
}
