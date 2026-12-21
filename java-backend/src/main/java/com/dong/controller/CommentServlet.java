package com.dong.controller;

import com.dong.common.Result;
import com.dong.dao.HotVideoDao;
import com.dong.entity.User;
import com.dong.service.VideoCommentService;
import com.dong.util.JsonUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 电影评论接口（/api/comment/*）：
 *   GET  /api/comment/list?videoId=1        —— 评论树（游客可看；登录用户带 liked 高亮）
 *   GET  /api/comment/list?title=片名       —— 按片名查（播放页未入库时返回空列表）
 *   GET  /api/comment/mine                  —— 我的全部评论（需登录，带片名/海报，个人中心用）
 *   POST /api/comment/add                   —— 发评论/回复 {"videoId":1,"content":"...",
 *                                              "images":["/upload/comment/x.jpg"],"score":8.5,"parentId":0}
 *   POST /api/comment/delete                —— 删本人评论 {"id":1}（连带回复）
 *   POST /api/comment/like                  —— 点赞/取消切换 {"id":1}
 *
 * 读接口不设登录拦截（CorsFilter/AutoLoginFilter 仍生效）；
 * 写接口在方法内校验 Session（未登录返回 401），图片上传走 CommentUploadServlet。
 */
@WebServlet("/api/comment/*")
public class CommentServlet extends HttpServlet {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final HotVideoDao HOT_DAO = new HotVideoDao();

    private User currentUser(HttpServletRequest req) {
        HttpSession session = req.getSession(false);
        return session == null ? null : (User) session.getAttribute("loginUser");
    }

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String path = req.getPathInfo() == null ? "" : req.getPathInfo();
        if ("/mine".equals(path)) {
            // 我的评论（个人中心）：必须登录
            User me = currentUser(req);
            if (me == null) { JsonUtil.writeJson(resp, Result.unauthorized("未登录，请先登录")); return; }
            try {
                JsonUtil.writeJson(resp, Result.ok(VideoCommentService.mine(me.getId())));
            } catch (Exception e) {
                e.printStackTrace();
                JsonUtil.writeJson(resp, Result.fail("查询我的评论失败：" + e.getMessage()));
            }
            return;
        }
        if (!"/list".equals(path)) {
            JsonUtil.writeJson(resp, Result.fail("接口不存在：" + path));
            return;
        }
        try {
            long videoId = 0;
            try { videoId = Long.parseLong(req.getParameter("videoId")); } catch (Exception ignore) {}
            if (videoId <= 0) {
                String title = req.getParameter("title");
                if (title != null && !title.isBlank()) {
                    Long id = HOT_DAO.idByTitle(title.trim());
                    if (id == null) {
                        // 还没人播过这部片（未入库）：没有评论，返回空
                        Map<String, Object> empty = new HashMap<>();
                        empty.put("total", 0);
                        empty.put("list", new ArrayList<>());
                        empty.put("videoId", 0);
                        JsonUtil.writeJson(resp, Result.ok(empty));
                        return;
                    }
                    videoId = id;
                }
            }
            if (videoId <= 0) { JsonUtil.writeJson(resp, Result.fail("缺少参数 videoId 或 title")); return; }

            User user = currentUser(req);
            Map<String, Object> data = VideoCommentService.list(videoId, user == null ? 0 : user.getId());
            data.put("videoId", videoId);
            JsonUtil.writeJson(resp, Result.ok(data));
        } catch (Exception e) {
            e.printStackTrace();
            JsonUtil.writeJson(resp, Result.fail("查询评论失败：" + e.getMessage()));
        }
    }

    @Override
    protected void doPost(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        User user = currentUser(req);
        if (user == null) { JsonUtil.writeJson(resp, Result.unauthorized("未登录，请先登录")); return; }

        String path = req.getPathInfo() == null ? "" : req.getPathInfo();
        try {
            JsonNode body = MAPPER.readTree(req.getInputStream());
            switch (path) {
                case "/add" -> {
                    long videoId = body.path("videoId").asLong(0);
                    String content = body.path("content").asText("");
                    BigDecimal score = body.hasNonNull("score") ? body.get("score").decimalValue() : null;
                    long parentId = body.path("parentId").asLong(0);
                    Long replyUserId = body.hasNonNull("replyUserId") ? body.get("replyUserId").asLong() : null;
                    List<String> images = new ArrayList<>();
                    if (body.path("images").isArray()) {
                        body.get("images").forEach(n -> images.add(n.asText()));
                    }
                    long id = VideoCommentService.add(user.getId(), videoId, content, images, score, parentId, replyUserId);
                    Map<String, Object> data = new HashMap<>();
                    data.put("id", id);
                    JsonUtil.writeJson(resp, Result.ok(data));
                }
                case "/delete" -> {
                    long id = body.path("id").asLong(0);
                    if (id <= 0) { JsonUtil.writeJson(resp, Result.fail("缺少参数 id")); return; }
                    boolean ok = VideoCommentService.delete(user.getId(), id);
                    if (!ok) { JsonUtil.writeJson(resp, Result.fail("评论不存在或不是你的")); return; }
                    JsonUtil.writeJson(resp, Result.ok());
                }
                case "/like" -> {
                    long id = body.path("id").asLong(0);
                    if (id <= 0) { JsonUtil.writeJson(resp, Result.fail("缺少参数 id")); return; }
                    boolean liked = VideoCommentService.toggleLike(user.getId(), id);
                    Map<String, Object> data = new HashMap<>();
                    data.put("liked", liked);
                    JsonUtil.writeJson(resp, Result.ok(data));
                }
                default -> JsonUtil.writeJson(resp, Result.fail("接口不存在：" + path));
            }
        } catch (IllegalArgumentException e) {
            JsonUtil.writeJson(resp, Result.fail(e.getMessage()));
        } catch (Exception e) {
            e.printStackTrace();
            JsonUtil.writeJson(resp, Result.fail("评论操作失败：" + e.getMessage()));
        }
    }
}
