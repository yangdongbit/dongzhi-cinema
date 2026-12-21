package com.dong.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.math.BigDecimal;
import java.util.Date;

/**
 * 实体类：hot_video 热门影视表
 * 装 AI Agent 生成的热门电影/电视剧榜单（也可手动维护）
 */
public class HotVideo {
    private long id;
    private String title;           // 片名
    private String category;        // 分类：电影/电视剧/动漫/综艺/纪录片
    private Integer year;           // 年份（可能缺失）
    private BigDecimal rating;      // 评分 0.0~10.0
    private String reason;          // 推荐理由（AI 生成）
    private String poster;          // 海报 URL（暂空，后续接海报接口）
    private int sort;               // 排序权重，越小越靠前
    private int status;             // 1 上架 0 下架
    private Date createdAt;
    private Date updatedAt;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public Integer getYear() { return year; }
    public void setYear(Integer year) { this.year = year; }
    public BigDecimal getRating() { return rating; }
    public void setRating(BigDecimal rating) { this.rating = rating; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getPoster() { return poster; }
    public void setPoster(String poster) { this.poster = poster; }
    public int getSort() { return sort; }
    public void setSort(int sort) { this.sort = sort; }
    /** 内部状态字段，不需要返回给前端 */
    @JsonIgnore
    public int getStatus() { return status; }
    public void setStatus(int status) { this.status = status; }
    public Date getCreatedAt() { return createdAt; }
    public void setCreatedAt(Date createdAt) { this.createdAt = createdAt; }
    public Date getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Date updatedAt) { this.updatedAt = updatedAt; }
}
