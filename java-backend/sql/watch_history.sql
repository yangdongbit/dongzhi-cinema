-- ============================================================
-- 冬至放映厅 · 用户观看历史表
-- 库：video
-- 说明：播放成功后影片必定已入 hot_video 表，
--       所以历史表直接用 video_id 关联 hot_video.id，
--       片名/海报/分类等信息查询时 JOIN hot_video 获取，不冗余存储。
-- 软删除：删除历史只置 is_deleted=1；删过又重看时通过唯一键
--        ON DUPLICATE KEY UPDATE 把 is_deleted 翻回 0、watch_count+1。
-- ============================================================
USE video;

DROP TABLE IF EXISTS `watch_history`;

CREATE TABLE `watch_history` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id` bigint NOT NULL COMMENT '用户ID（关联 user.id）',
  `video_id` bigint NOT NULL COMMENT '影片ID（关联 hot_video.id，播放成功已入库）',
  `line_name` varchar(50) DEFAULT '' COMMENT '播放线路名（如：腾讯/备用线路1）',
  `episode` varchar(50) DEFAULT '' COMMENT '观看的集数（电影为空）',
  `watch_count` int NOT NULL DEFAULT '1' COMMENT '观看次数（每播一次+1）',
  `is_deleted` tinyint NOT NULL DEFAULT '0' COMMENT '软删除：0正常 1已删除',
  `last_watched_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '最近观看时间',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '首次观看时间',
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_video` (`user_id`,`video_id`),
  KEY `idx_user_deleted_time` (`user_id`,`is_deleted`,`last_watched_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户观看历史表';