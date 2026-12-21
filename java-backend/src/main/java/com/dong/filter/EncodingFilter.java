package com.dong.filter;

import jakarta.servlet.*;
import java.io.IOException;

/**
 * 过滤器 1：统一请求/响应编码为 UTF-8，防止中文乱码
 */
public class EncodingFilter implements Filter {
    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        request.setCharacterEncoding("UTF-8");
        // 二进制流接口（HLS 分片/密钥等）不能预设响应编码：
        // 否则 Tomcat 会给 video/mp2t 追加 ";charset=UTF-8"，且大分片在
        // chain 返回前就已提交，事后改 Content-Type 无效
        String path = (request instanceof jakarta.servlet.http.HttpServletRequest hr)
                ? hr.getRequestURI() : "";
        // /upload/comment/* 输出图片二进制，同理不能追加 charset
        if (!path.endsWith("/api/video/hls") && !path.contains("/upload/comment/")) {
            response.setCharacterEncoding("UTF-8");
        }
        chain.doFilter(request, response); // 放行，交给下一个过滤器/Servlet
    }
}
