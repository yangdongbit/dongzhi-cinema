package com.dong.service;

import com.dong.dao.VideoCommentDao;
import com.dong.entity.VideoComment;
import com.dong.util.UploadUtil;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Service 层：电影评论业务
 *   list   —— 一部片的评论树（一级评论 + replies 回复，带 liked 高亮）
 *   add    —— 发评论/回复（内容、图片路径、评分校验）
 *   delete —— 只能删自己的
 *   like   —— 点赞/取消赞切换
 */
public class VideoCommentService {

    private static final VideoCommentDao DAO = new VideoCommentDao();
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 一条评论最多带 9 张图；图片路径必须是本后端上传目录（防止外链/任意路径入库） */
    private static final int MAX_IMAGES = 9;
    private static final String IMAGE_PREFIX = "/upload/comment/";

    /**
     * 评论树：一级评论时间倒序（新的在前），每条的回复时间正序。
     * @param userId 当前登录用户 id（未登录传 0，liked 全 false）
     */
    public static Map<String, Object> list(long videoId, long userId) throws Exception {
        List<VideoComment> all = DAO.listByVideo(videoId);
        Set<Long> liked = userId > 0 ? new HashSet<>(DAO.likedIds(videoId, userId)) : Collections.emptySet();

        Map<Long, VideoComment> byId = new HashMap<>();
        List<VideoComment> roots = new ArrayList<>();
        for (VideoComment c : all) {
            c.setImages(parseImages(c.getImagesJson()));
            c.setLiked(liked.contains(c.getId()));
            c.setReplies(new ArrayList<>());
            byId.put(c.getId(), c);
        }
        for (VideoComment c : all) {
            if (c.getParentId() == null || c.getParentId() == 0) {
                roots.add(c);
            } else {
                VideoComment parent = byId.get(c.getParentId());
                if (parent != null) {
                    // 回复挂在一级评论下（回复的回复也平铺到同一层，靠 replyNickname 区分）
                    VideoComment root = parent.getParentId() != null && parent.getParentId() != 0
                            ? byId.getOrDefault(parent.getParentId(), parent) : parent;
                    root.getReplies().add(c);
                }
                // 父评论已删的孤儿回复不展示
            }
        }
        Collections.reverse(roots); // 一级评论新的在前，回复保持正序

        Map<String, Object> data = new HashMap<>();
        data.put("total", all.size());
        data.put("list", roots);
        return data;
    }

    /**
     * 发表评论/回复。parentId>0 时校验父评论存在且属于同一部片，
     * replyUserId 缺省取父评论作者（回复的回复可显式传被回复人）。
     * @return 新评论 id
     */
    public static long add(long userId, long videoId, String content, List<String> images,
                           BigDecimal score, long parentId, Long replyUserId) throws Exception {
        content = content == null ? "" : content.trim();
        if (content.isEmpty()) throw new IllegalArgumentException("评论内容不能为空");
        if (content.length() > 1000) throw new IllegalArgumentException("评论最多 1000 字");
        if (videoId <= 0) throw new IllegalArgumentException("缺少影片 id");
        if (score != null && (score.compareTo(BigDecimal.ZERO) < 0 || score.compareTo(BigDecimal.TEN) > 0)) {
            throw new IllegalArgumentException("评分必须在 0~10 之间");
        }

        List<String> paths = new ArrayList<>();
        if (images != null) {
            for (String p : images) {
                if (p == null || !p.startsWith(IMAGE_PREFIX) || p.contains("..")) {
                    throw new IllegalArgumentException("图片路径不合法（必须先走上传接口）");
                }
                paths.add(p);
            }
            if (paths.size() > MAX_IMAGES) throw new IllegalArgumentException("最多上传 " + MAX_IMAGES + " 张图");
        }

        if (parentId > 0) {
            VideoComment parent = DAO.getById(parentId);
            if (parent == null) throw new IllegalArgumentException("要回复的评论不存在或已删除");
            if (parent.getVideoId() != videoId) throw new IllegalArgumentException("评论与影片不匹配");
            // 回复永远挂在一级评论下
            if (parent.getParentId() != null && parent.getParentId() != 0) {
                if (replyUserId == null) replyUserId = parent.getUserId();
                parentId = parent.getParentId();
            } else if (replyUserId == null) {
                replyUserId = parent.getUserId();
            }
            score = null; // 回复不带评分
            paths.clear(); // 回复不带图
        }

        String imagesJson = paths.isEmpty() ? null : MAPPER.writeValueAsString(paths);
        return DAO.insert(userId, videoId, content, imagesJson, score, parentId, replyUserId);
    }

    /**
     * 删除本人评论：连带回复、点赞记录，**并把评论及回复的配图从后端磁盘删掉**。
     * 先取图片路径 → 删库（事务） → 删成功后再删磁盘文件。
     * 文件删失败不影响评论删除结果（只打日志，避免磁盘异常导致接口报错）。
     * @return true = 确实删到了
     */
    public static boolean delete(long userId, long commentId) throws Exception {
        // 先把这条评论 + 它所有回复的配图路径收集好（删库后就查不到了）
        List<String> imagePaths = new ArrayList<>();
        for (String json : DAO.imagesJsonOfWithReplies(commentId)) {
            imagePaths.addAll(parseImages(json));
        }

        boolean deleted = DAO.delete(userId, commentId);
        if (deleted) {
            for (String path : imagePaths) {
                if (path == null || !path.startsWith(IMAGE_PREFIX)) continue;
                java.nio.file.Path file = UploadUtil.resolveCommentImage(path.substring(IMAGE_PREFIX.length()));
                if (file == null) continue;
                try {
                    java.nio.file.Files.deleteIfExists(file);
                    System.out.println("[Comment] 评论删除，配图已清理：" + file.getFileName());
                } catch (Exception e) {
                    System.err.println("[Comment] 配图删除失败（不影响评论删除）：" + file + " -> " + e.getMessage());
                }
            }
        }
        return deleted;
    }

    /**
     * 「我的评论」：当前用户全部评论（含回复），带片名/海报，新的在前。
     * 供个人中心展示与删除。
     */
    public static Map<String, Object> mine(long userId) throws Exception {
        List<VideoComment> all = DAO.listByUser(userId);
        for (VideoComment c : all) {
            c.setImages(parseImages(c.getImagesJson()));
            c.setLiked(false); // 自己的列表不做点赞高亮
            c.setReplies(null);
        }
        Map<String, Object> data = new HashMap<>();
        data.put("total", all.size());
        data.put("list", all);
        return data;
    }

    /**
     * 点赞切换：没点过就点赞，点过就取消。
     * @return true = 现在是已赞状态
     */
    public static boolean toggleLike(long userId, long commentId) throws Exception {
        VideoComment c = DAO.getById(commentId);
        if (c == null) throw new IllegalArgumentException("评论不存在或已删除");
        if (DAO.like(commentId, userId)) return true;
        DAO.unlike(commentId, userId);
        return false;
    }

    /** 库里 images JSON 字符串 -> List<String>，坏数据容错为空数组 */
    private static List<String> parseImages(String json) {
        if (json == null || json.isBlank() || "null".equals(json)) return new ArrayList<>();
        try {
            return MAPPER.readValue(json, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }
}
