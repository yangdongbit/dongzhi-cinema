package com.dong.controller;

import com.dong.common.Result;
import com.dong.service.XbyService;
import com.dong.util.JsonUtil;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * 生成播放地址 GET /api/video/play?url=剧集地址&platform=线路key&source=main|backup
 *
 * 按平台规则处理：
 *   jsm3u8/jsyun 直连返回 m3u8；qq/qiyi 等大平台加密成 v2 令牌走解析播放器；
 *   备用源 dytt 系拼专用解析。返回 { url }，前端拿 url 播放或跳播放页。
 */
@WebServlet("/api/video/play")
public class VideoPlayServlet extends HttpServlet {

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String url = req.getParameter("url");
        String platform = req.getParameter("platform");
        String source = "backup".equals(req.getParameter("source")) ? "backup" : "main";
        if (url == null || (!url.startsWith("http://") && !url.startsWith("https://"))) {
            JsonUtil.writeJson(resp, Result.fail("参数 url 必须是 http/https 剧集地址"));
            return;
        }
        try {
            // 按原始剧集地址+平台分类（与冬冬视频 episode_kind 一致）：
            // hls=m3u8（hls.js）/ file=mp4/flv（video 直连）/ page=解析播放器 iframe
            String kind = XbyService.episodeKind(url, platform);
            // hls/file 直接播原始地址（原版 startDirect 不经过 build_play_url，
            // 否则备用源 m3u8 会被包成 HTML 解析页，hls.js 拿到 HTML 必然播放失败）
            String playUrl = "page".equals(kind) ? XbyService.buildPlayUrl(url, platform, source) : url.trim();
            Map<String, Object> data = new HashMap<>();
            data.put("url", playUrl);
            data.put("kind", kind);
            JsonUtil.writeJson(resp, Result.ok(data));
        } catch (Exception e) {
            e.printStackTrace();
            JsonUtil.writeJson(resp, Result.fail("生成播放地址失败：" + e.getMessage()));
        }
    }
}
