package com.dong.filter;

import com.dong.entity.User;
import com.dong.service.UserService;
import com.dong.util.RememberToken;

import jakarta.servlet.*;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;

/**
 * 过滤器 4：自动登录（“记住我”持久登录）
 *
 * 挂在 /* 上，在 LoginFilter 之前执行：
 *   Session 里已有 loginUser → 直接放行（绝大多数请求走这条，零开销）
 *   Session 没有登录态，但浏览器带了合法的 rememberMe Cookie
 *     → 按令牌里的 userId 查库 → 重建 Session 登录态 → 放行
 *
 * 这样 Session 30 分钟过期、关浏览器、甚至后端重启后，
 * 7 天内再打开网站都自动恢复登录，不用重新扫码。
 * 退出登录时 LogoutServlet 会把 rememberMe Cookie 一并清掉，不会“退了又自动登上”。
 */
public class AutoLoginFilter implements Filter {

    public static final String COOKIE_NAME = "rememberMe";
    private final UserService userService = new UserService();

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest req = (HttpServletRequest) request;
        HttpServletResponse resp = (HttpServletResponse) response;

        HttpSession session = req.getSession(false);
        boolean loggedIn = session != null && session.getAttribute("loginUser") != null;

        if (!loggedIn) {
            String token = findCookie(req);
            long userId = RememberToken.verify(token);
            if (userId > 0) {
                try {
                    User user = userService.getById(userId);
                    if (user != null && (user.getStatus() == null || user.getStatus() != 0)) {
                        // 重建 Session：LoginFilter / 业务代码从此照常拿到 loginUser
                        req.getSession().setAttribute("loginUser", user);
                    } else {
                        clearCookie(resp); // 用户被删/被禁用 → 令牌作废
                    }
                } catch (Exception e) {
                    // 查库失败不拦截请求，当作未登录继续（LoginFilter 会给 401）
                    e.printStackTrace();
                }
            } else if (token != null) {
                clearCookie(resp); // 伪造/过期令牌 → 顺手清掉
            }
        }
        chain.doFilter(request, response);
    }

    private String findCookie(HttpServletRequest req) {
        Cookie[] cookies = req.getCookies();
        if (cookies == null) return null;
        for (Cookie c : cookies) {
            if (COOKIE_NAME.equals(c.getName())) return c.getValue();
        }
        return null;
    }

    private void clearCookie(HttpServletResponse resp) {
        Cookie c = new Cookie(COOKIE_NAME, "");
        c.setMaxAge(0);
        c.setPath("/");
        resp.addCookie(c);
    }
}
