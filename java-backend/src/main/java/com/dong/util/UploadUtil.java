package com.dong.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 上传目录工具：评论图片统一存「后端服务器磁盘」，不放 war 里 ——
 * war 重新打包部署会清掉 webapp 目录，图片存里面就丢了。
 *
 * 目录固定在 用户目录/.dong-video-upload/comment/（如 C:\Users\杨冬\.dong-video-upload\comment）。
 * 数据库 images 列只存相对路径 /upload/comment/xxx.jpg，
 * 访问时由 UploadImageServlet 映射回磁盘文件流输出。
 */
public class UploadUtil {

    /** 评论图片的 URL 前缀（也是入库路径前缀） */
    public static final String COMMENT_URL_PREFIX = "/upload/comment/";

    private static Path baseDir;

    /** 由 AppInitListener 在应用启动时调用：建目录 */
    public static void init() {
        baseDir = Paths.get(System.getProperty("user.home"), ".dong-video-upload");
        try {
            Files.createDirectories(baseDir.resolve("comment"));
            System.out.println("[UploadUtil] 上传目录就绪：" + baseDir);
        } catch (IOException e) {
            System.err.println("[UploadUtil] 创建上传目录失败：" + e.getMessage());
        }
    }

    /** 评论图片磁盘目录 */
    public static Path commentDir() {
        if (baseDir == null) init();
        return baseDir.resolve("comment");
    }

    /**
     * 把 URL 相对路径解析成磁盘文件；只允许 comment 目录下的纯文件名，
     * 拒绝 ..、斜杠等路径穿越。文件不存在返回 null。
     */
    public static Path resolveCommentImage(String fileName) {
        if (fileName == null || !fileName.matches("[A-Za-z0-9_-]+\\.(jpg|jpeg|png|gif|webp)")) {
            return null;
        }
        Path p = commentDir().resolve(fileName);
        return Files.isRegularFile(p) ? p : null;
    }
}
