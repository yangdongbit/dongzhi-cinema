package com.dong.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.util.Date;

/**
 * 实体层（Model）：对应 video 库的 watch_history 观看历史表。
 * 历史只存 user_id + video_id 关联，影片信息（title/category/poster…）
 * 由 JOIN hot_video 带出，海报刷新后历史页自动跟着新。
 */
public class WatchHistory {
    private Long id;
    private Long userId;
    private Long videoId;
    private String lineName;          // 最近一次播放线路名（腾讯/极速M3U8…）
    private String episode;           // 最近一次观看的集数（电影为空）
    private Integer watchCount;       // 观看次数
    @JsonIgnore                       // 软删除标记不返回给前端（查询已过滤 is_deleted=0）
    private Integer isDeleted;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date lastWatchedAt;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createdAt;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date updatedAt;

    /* ---- JOIN hot_video 带出的影片信息（不属于 watch_history 表本身） ---- */
    private String title;
    private String category;
    private String poster;
    private Integer year;
    private java.math.BigDecimal rating;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public Long getVideoId() { return videoId; }
    public void setVideoId(Long videoId) { this.videoId = videoId; }
    public String getLineName() { return lineName; }
    public void setLineName(String lineName) { this.lineName = lineName; }
    public String getEpisode() { return episode; }
    public void setEpisode(String episode) { this.episode = episode; }
    public Integer getWatchCount() { return watchCount; }
    public void setWatchCount(Integer watchCount) { this.watchCount = watchCount; }
    public Integer getIsDeleted() { return isDeleted; }
    public void setIsDeleted(Integer isDeleted) { this.isDeleted = isDeleted; }
    public Date getLastWatchedAt() { return lastWatchedAt; }
    public void setLastWatchedAt(Date lastWatchedAt) { this.lastWatchedAt = lastWatchedAt; }
    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }
    public Date getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Date updatedAt) { this.updatedAt = updatedAt; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getPoster() { return poster; }
    public void setPoster(String poster) { this.poster = poster; }
    public Integer getYear() { return year; }
    public void setYear(Integer year) { this.year = year; }
    public java.math.BigDecimal getRating() { return rating; }
    public void setRating(java.math.BigDecimal rating) { this.rating = rating; }
}