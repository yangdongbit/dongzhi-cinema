USE video;
SET @uid = (SELECT id FROM user LIMIT 1);
SET @vid = (SELECT id FROM hot_video WHERE title='狂飙' LIMIT 1);
SELECT CONCAT('uid=', @uid, ' vid=', @vid) AS ids;

-- 模拟 Dao.record：第一次观看
INSERT INTO watch_history (user_id, video_id, line_name, episode) VALUES (@uid, @vid, '腾讯', '第1集')
ON DUPLICATE KEY UPDATE watch_count = watch_count + 1, line_name = VALUES(line_name), episode = VALUES(episode), is_deleted = 0, last_watched_at = NOW();

-- 第二次观看（应 count=2，线路/集数刷新）
INSERT INTO watch_history (user_id, video_id, line_name, episode) VALUES (@uid, @vid, '极速M3U8', '第5集')
ON DUPLICATE KEY UPDATE watch_count = watch_count + 1, line_name = VALUES(line_name), episode = VALUES(episode), is_deleted = 0, last_watched_at = NOW();
SELECT id, watch_count, line_name, episode, is_deleted FROM watch_history WHERE user_id=@uid AND video_id=@vid;

-- 软删除（应 deleted=1，行还在）
UPDATE watch_history SET is_deleted=1 WHERE user_id=@uid AND video_id=@vid AND is_deleted=0;
SELECT COUNT(*) AS visible_after_delete FROM watch_history WHERE user_id=@uid AND is_deleted=0;

-- 删过又重看（应复活：is_deleted=0，count=3）
INSERT INTO watch_history (user_id, video_id, line_name, episode) VALUES (@uid, @vid, '腾讯', '第6集')
ON DUPLICATE KEY UPDATE watch_count = watch_count + 1, line_name = VALUES(line_name), episode = VALUES(episode), is_deleted = 0, last_watched_at = NOW();
SELECT id, watch_count, line_name, episode, is_deleted FROM watch_history WHERE user_id=@uid AND video_id=@vid;

-- 模拟 listByUser 的 JOIN 查询（应带出片名/分类/海报）
SELECT h.id, v.title, v.category, h.line_name AS lineName, h.episode, h.watch_count AS watchCount,
       h.last_watched_at AS lastWatchedAt, IF(v.poster='' OR v.poster IS NULL,'无海报','有海报') AS poster
FROM watch_history h JOIN hot_video v ON v.id = h.video_id
WHERE h.user_id = @uid AND h.is_deleted = 0
ORDER BY h.last_watched_at DESC LIMIT 10;

-- 测试完清理测试行（物理删除仅限本次测试数据）
DELETE FROM watch_history WHERE user_id=@uid AND video_id=@vid;
SELECT COUNT(*) AS rows_left FROM watch_history;