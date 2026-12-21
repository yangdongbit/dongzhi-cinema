-- ============================================================
-- 冬至放映厅 · 用户个性化推荐表
-- 库：video
-- 说明：由 LangChain Agent（千问）根据用户观看历史（watch_history）
--       分析口味后生成的专属推荐，每个用户一份列表。
-- 关键点：
--   1. 推荐的影片可能库里还没有（hot_video 中不存在），
--      所以片名/分类/年份/评分/海报等信息直接冗余存在本表；
--      video_id 允许 NULL，等影片入库（video/save）后再回填关联。
--   2. reason 存 AI 针对该用户的个性化推荐理由
--      （如"你最近看了《南京照相馆》，这部同题材的…"）。
--   3. batch_no 批次号（时间戳字符串）：Agent 每次重新生成算一批，
--      查询时取该用户最新批次即可，旧批次留作记录也可定期清理。
--   4. 软删除：用户点"不感兴趣"置 is_deleted=1，
--      同一部片再次被推荐时 ON DUPLICATE KEY UPDATE 复活并换批次。
-- 执行方式：mysql -uroot -p video < user_recommend.sql
--          或在 Navicat 里直接运行
-- ============================================================
USE video;

DROP TABLE IF EXISTS `user_recommend`;

CREATE TABLE `user_recommend` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id` bigint NOT NULL COMMENT '用户ID（关联 user.id）',
  `video_id` bigint DEFAULT NULL COMMENT '影片ID（关联 hot_video.id；库里还没有时为 NULL，入库后回填）',
  `title` varchar(100) NOT NULL COMMENT '片名（冗余存储，影片可能尚未入库）',
  `category` varchar(20) NOT NULL DEFAULT '电影' COMMENT '分类：电影/电视剧/动漫/综艺/纪录片',
  `year` int DEFAULT NULL COMMENT '年份',
  `rating` decimal(3,1) DEFAULT NULL COMMENT '评分（0.0~10.0，AI给出）',
  `poster` varchar(500) DEFAULT '' COMMENT '海报URL（可空，后面接海报接口补）',
  `reason` varchar(255) DEFAULT '' COMMENT '个性化推荐理由（AI结合该用户观看历史生成）',
  `batch_no` varchar(20) NOT NULL DEFAULT '' COMMENT '推荐批次号（如20261216183000，取用户最新批次展示）',
  `sort` int NOT NULL DEFAULT 0 COMMENT '批内排序，越小越靠前（AI推荐优先级）',
  `is_deleted` tinyint NOT NULL DEFAULT 0 COMMENT '软删除：0正常 1不感兴趣',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '推荐生成时间',
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_title_category` (`user_id`,`title`,`category`),
  KEY `idx_user_batch` (`user_id`,`batch_no`,`is_deleted`,`sort`),
  KEY `idx_video` (`video_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户个性化推荐表（Agent根据观看历史生成）';