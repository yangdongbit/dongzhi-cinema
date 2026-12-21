package com.dong.controller;

import com.dong.common.Result;
import com.dong.util.JsonUtil;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * 测试接口 GET /api/hello
 * 返回「杨冬你好」，用来验证部署 + 中文编码是否正常
 * 可选参数 ?name=xxx 自定义称呼，如 /api/hello?name=张三
 */
@WebServlet("/api/hello")
public class HelloServlet extends HttpServlet {
    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String name = req.getParameter("name");
        if (name == null || name.isBlank()) {
            name = "杨冬";
        }
        Map<String, Object> data = new HashMap<>();
        data.put("message", name + "你好");
        data.put("time", System.currentTimeMillis());
        JsonUtil.writeJson(resp, Result.ok(data));
    }
}