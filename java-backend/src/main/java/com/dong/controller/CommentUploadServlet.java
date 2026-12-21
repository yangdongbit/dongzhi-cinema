package com.dong.controller;

import com.dong.common.Result;
import com.dong.entity.User;
import com.dong.util.JsonUtil;
import com.dong.util.UploadUtil;

import jakarta.servlet.ServletException;
import jakarta.servlet.annotation.MultipartConfig;
import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.Part;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 评论图片上传 POST /api/comment/upload（multipart/form-data，字段名 file，需登录）
 *
 * 图片文件存「后端磁盘目录」（UploadUtil：~/.dong-video-upload/comment/），
 * 数据库只存相对路径 /upload/comment/xxx.jpg —— 前后端分离下前端拿这个路径
 * 拼 /java 前缀访问（UploadImageServlet 流式输出）。
 *
 * 校验：登录态、大小 ≤5MB、真实图片魔数（jpg/png/gif/webp），
 * 文件名用 UUID 重命名（防路径穿越/覆盖），按内容定扩展名。
 */
@WebServlet("/api/comment/upload")
@MultipartConfig(maxFileSize = 5 * 1024 * 1024, maxRequestSize = 6 * 1024 * 1024)
public class CommentUploadServlet extends HttpServlet {

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        HttpSession session = req.getSession(false);
        User user = session == null ? null : (User) session.getAttribute("loginUser");
        if (user == null) { JsonUtil.writeJson(resp, Result.unauthorized("未登录，请先登录")); return; }

        try {
            Part part = req.getPart("file");
            if (part == null || part.getSize() <= 0) {
                JsonUtil.writeJson(resp, Result.fail("没有收到图片（form-data 字段名必须是 file）"));
                return;
            }
            if (part.getSize() > 5 * 1024 * 1024) {
                JsonUtil.writeJson(resp, Result.fail("图片不能超过 5MB"));
                return;
            }

            // 读文件头判真实类型（不信 Content-Type / 原文件名）
            byte[] head = new byte[12];
            try (InputStream in = part.getInputStream()) {
                int n = in.readNBytes(head, 0, head.length);
                if (n < 12) { JsonUtil.writeJson(resp, Result.fail("文件太小，不是有效图片")); return; }
            }
            String ext = sniffImage(head);
            if (ext == null) {
                JsonUtil.writeJson(resp, Result.fail("只支持 jpg / png / gif / webp 图片"));
                return;
            }

            String fileName = UUID.randomUUID().toString().replace("-", "") + "." + ext;
            Path dest = UploadUtil.commentDir().resolve(fileName);
            try (InputStream in = part.getInputStream()) {
                Files.copy(in, dest, StandardCopyOption.REPLACE_EXISTING);
            }

            String url = UploadUtil.COMMENT_URL_PREFIX + fileName; // 入库用的相对路径
            Map<String, Object> data = new HashMap<>();
            data.put("url", url);
            data.put("size", part.getSize());
            System.out.println("[CommentUpload] 用户 " + user.getId() + " 上传评论图片：" + dest);
            JsonUtil.writeJson(resp, Result.ok(data));
        } catch (IllegalStateException e) {
            JsonUtil.writeJson(resp, Result.fail("图片超过大小限制（单张 5MB）"));
        } catch (ServletException e) {
            JsonUtil.writeJson(resp, Result.fail("请求必须是 multipart/form-data"));
        } catch (Exception e) {
            e.printStackTrace();
            JsonUtil.writeJson(resp, Result.fail("上传失败：" + e.getMessage()));
        }
    }

    /** 按文件头魔数识别图片类型，不认识返回 null */
    private String sniffImage(byte[] h) {
        // JPEG: FF D8 FF
        if ((h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF) return "jpg";
        // PNG: 89 50 4E 47 0D 0A 1A 0A
        if ((h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G') return "png";
        // GIF: GIF87a / GIF89a
        if (h[0] == 'G' && h[1] == 'I' && h[2] == 'F' && h[3] == '8') return "gif";
        // WEBP: RIFF....WEBP
        if (h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F'
                && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P') return "webp";
        return null;
    }
}
