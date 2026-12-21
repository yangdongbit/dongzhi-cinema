package com.dong.controller;

import com.dong.util.UploadUtil;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 上传图片访问 GET /upload/comment/xxx.jpg（游客可看，评论配图是公开内容）
 *
 * 图片实际存后端磁盘（~/.dong-video-upload/comment/），数据库只存这个相对路径。
 * 本 Servlet 把 URL 映射回磁盘文件流式输出，带浏览器缓存头。
 * 文件名白名单校验（UploadUtil），杜绝路径穿越读任意文件。
 */
@WebServlet("/upload/comment/*")
public class UploadImageServlet extends HttpServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String path = req.getPathInfo(); // /xxx.jpg
        String fileName = path == null ? null : path.substring(1);
        Path file = UploadUtil.resolveCommentImage(fileName);
        if (file == null) {
            resp.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        String name = fileName.toLowerCase();
        String type = name.endsWith(".png") ? "image/png"
                : name.endsWith(".gif") ? "image/gif"
                : name.endsWith(".webp") ? "image/webp" : "image/jpeg";
        resp.setContentType(type);
        resp.setContentLengthLong(Files.size(file));
        resp.setHeader("Cache-Control", "public, max-age=604800"); // 文件名唯一，缓存 7 天
        Files.copy(file, resp.getOutputStream());
    }
}
