package com.dong.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

/**
 * 实体层（Model）：对应 video 库的 video_comment 电影评论表。
 * images 列在库里是 JSON 数组（存图片相对路径，如 ["/upload/comment/xxx.jpg"]），
 * DAO 用 JSON_IMAGES(images) 取成字符串，再解析成 List<String> 给前端。
 * 评论人昵称/头像由 JOIN user 带出；回复树在 Service 层组装。
 */
public class VideoComment {
    private Long id;
    private Long userId;
    private Long videoId;
    private String content;
    private List<String> images;      // 配图相对路径列表（无图为空数组）
    private BigDecimal score;         // 评分 0.0~10.0，可空（只评论不打分）
    private Long parentId;            // 0=一级评论，非0=回复
    private Long replyUserId;         // 被回复的用户ID（展示"回复 @某人"）
    private Integer likeCount;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createdAt;

    /* ---- JOIN user 带出的评论人信息（不属于 video_comment 表本身） ---- */
    private String nickname;
    private String avatar;
    private String replyNickname;     // 被回复人昵称

    /* ---- 查询时拼装 ---- */
    private Boolean liked;            // 当前登录用户是否已点赞
    private List<VideoComment> replies; // 回复列表（一级评论才有）
    private String videoTitle;        // 「我的评论」JOIN hot_video 带出的片名
    private String videoPoster;       // 「我的评论」JOIN hot_video 带出的海报

    @JsonIgnore                       // DAO 中转字段：JSON 字符串形式的 images，不进接口返回
    private String imagesJson;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public Long getVideoId() { return videoId; }
    public void setVideoId(Long videoId) { this.videoId = videoId; }
    public String getContent() { return content; }
    public void setContent(String content) { this.content = content; }
    public List<String> getImages() { return images; }
    public void setImages(List<String> images) { this.images = images; }
    public BigDecimal getScore() { return score; }
    public void setScore(BigDecimal score) { this.score = score; }
    public Long getParentId() { return parentId; }
    public void setParentId(Long parentId) { this.parentId = parentId; }
    public Long getReplyUserId() { return replyUserId; }
    public void setReplyUserId(Long replyUserId) { this.replyUserId = replyUserId; }
    public Integer getLikeCount() { return likeCount; }
    public void setLikeCount(Integer likeCount) { this.likeCount = likeCount; }
    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }
    public String getNickname() { return nickname; }
    public void setNickname(String nickname) { this.nickname = nickname; }
    public String getAvatar() { return avatar; }
    public void setAvatar(String avatar) { this.avatar = avatar; }
    public String getReplyNickname() { return replyNickname; }
    public void setReplyNickname(String replyNickname) { this.replyNickname = replyNickname; }
    public Boolean getLiked() { return liked; }
    public void setLiked(Boolean liked) { this.liked = liked; }
    public List<VideoComment> getReplies() { return replies; }
    public void setReplies(List<VideoComment> replies) { this.replies = replies; }
    public String getVideoTitle() { return videoTitle; }
    public void setVideoTitle(String videoTitle) { this.videoTitle = videoTitle; }
    public String getVideoPoster() { return videoPoster; }
    public void setVideoPoster(String videoPoster) { this.videoPoster = videoPoster; }
    public String getImagesJson() { return imagesJson; }
    public void setImagesJson(String imagesJson) { this.imagesJson = imagesJson; }
}
