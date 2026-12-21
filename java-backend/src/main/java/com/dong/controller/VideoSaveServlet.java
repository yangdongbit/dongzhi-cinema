package com.dong.controller;

import com.dong.common.Result;
import com.dong.entity.User;
import com.dong.service.HotVideoService;
import com.dong.service.WatchHistoryService;
import com.dong.util.JsonUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * 播放入库 POST /api/video/save   body = 搜索接口返回的一条影片 JSON（normalizeVideo 结构）
 *
 * 前端在「真正开播成功」时调用（HLS manifest 解析成功 / video playing / 解析播放器开播消息），
 * 只有库里没有这个片名才插入 hot_video；已存在只补海报等空字段，绝不覆盖 AI 榜单数据。
 * 搜索本身不入库 —— 避免用户搜一次就把一堆无关结果灌进库。
 *
 * 联动观看历史：已登录用户入库成功后，自动往 watch_history 记一次观看
 * （body 可带 lineName/episode；重看 +1 次，软删除过的记录自动复活）。
 */
@WebServlet("/api/video/save")
public class VideoSaveServlet extends HttpServlet {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        try {
            JsonNode video = MAPPER.readTree(req.getInputStream());
            if (video == null || !video.isObject() || video.path("name").asText("").isBlank()) {
                JsonUtil.writeJson(resp, Result.fail("body 必须是搜索返回的影片 JSON（含 name）"));
                return;
            }
            ArrayNode one = MAPPER.createArrayNode();
            one.add(video);
            Long videoId = HotVideoService.saveSearchResults(one);

            Map<String, Object> data = new HashMap<>();
            data.put("saved", videoId != null ? 1 : 0);
            data.put("videoId", videoId);

            // 联动个性化推荐：这部片之前被推荐过但还没入库（video_id 为 NULL），现在回填关联。
            // 用库里规整后的片名（saveSearchResults 可能去掉了年份后缀），保证和推荐表的 title 对得上。
            if (videoId != null) {
                try {
                    com.dong.entity.HotVideo saved = new com.dong.dao.HotVideoDao().getById(videoId);
                    if (saved != null) {
                        com.dong.service.RecommendService.backfill(saved.getTitle(), videoId);
                    }
                } catch (Exception e) {
                    System.err.println("[VideoSave] 回填推荐 video_id 失败：" + e.getMessage());
                }
            }

            // 已登录用户：联动记观看历史（未登录只入库不记历史；记失败不影响播放）
            Object lu = req.getSession() == null ? null : req.getSession().getAttribute("loginUser");
            boolean historySaved = false;
            if (lu instanceof User user && videoId != null) {
                try {
                    WatchHistoryService.record(user.getId(), videoId,
                            video.path("lineName").asText(""), video.path("episode").asText(""));
                    historySaved = true;
                } catch (Exception e) {
                    System.err.println("[VideoSave] 记观看历史失败：" + e.getMessage());
                }
            }
            data.put("historySaved", historySaved);
            JsonUtil.writeJson(resp, Result.ok(data));
        } catch (Exception e) {
            e.printStackTrace();
            JsonUtil.writeJson(resp, Result.fail("播放入库失败：" + e.getMessage()));
        }
    }
}