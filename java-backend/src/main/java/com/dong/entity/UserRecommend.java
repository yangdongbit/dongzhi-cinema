package com.dong.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;

import java.math.BigDecimal;
import java.util.Date;

/**
 * 实体层（Model）：对应 video 库的 user_recommend 用户个性化推荐表。
 * 由 Agent 结合该用户观看历史生成；影片可能尚未入库（videoId 为 NULL），
 * 片名/分类/年份/评分冗余存本表，之后播放入库时回填 videoId。
 */
public class UserRecommend {
    private Long id;
    private Long userId;
    private Long videoId;             // 关联 hot_video.id；库里还没有时为 NULL
    private String title;
    private String category;          // 电影/电视剧/动漫/综艺/纪录片/短剧
    private Integer year;
    private BigDecimal rating;        // AI 给出的评分 0.0~10.0
    private String poster;            // 可空：库里有该片时 JOIN 带出最新海报
    private String reason;            // 个性化推荐理由（结合观看历史）
    private String batchNo;           // 推荐批次号（yyyyMMddHHmmss）
    private Integer sort;             // 批内排序（AI 推荐优先级）
    @JsonIgnore
    private Integer isDeleted;        // 软删除（不感兴趣），不返回给前端
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date createdAt;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss", timezone = "GMT+8")
    private Date updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public Long getVideoId() { return videoId; }
    public void setVideoId(Long videoId) { this.videoId = videoId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public Integer getYear() { return year; }
    public void setYear(Integer year) { this.year = year; }
    public BigDecimal getRating() { return rating; }
    public void setRating(BigDecimal rating) { this.rating = rating; }
    public String getPoster() { return poster; }
    public void setPoster(String poster) { this.poster = poster; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getBatchNo() { return batchNo; }
    public void setBatchNo(String batchNo) { this.batchNo = batchNo; }
    public Integer getSort() { return sort; }
    public void setSort(Integer sort) { this.sort = sort; }
    public Integer getIsDeleted() { return isDeleted; }
    public void setIsDeleted(Integer isDeleted) { this.isDeleted = isDeleted; }
    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }
    public Date getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Date updatedAt) { this.updatedAt = updatedAt; }
}