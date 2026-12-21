package com.dong.dao;

import com.dong.entity.WatchHistory;
import com.dong.util.CompatBeanProcessor;
import com.dong.util.DbUtil;
import org.apache.commons.dbutils.BasicRowProcessor;
import org.apache.commons.dbutils.QueryRunner;
import org.apache.commons.dbutils.handlers.BeanListHandler;

import java.sql.SQLException;
import java.util.List;

/**
 * DAO 层：watch_history 用户观看历史表
 * 三个核心操作：
 *   record     —— 播放成功记录（唯一键 uk_user_video 去重：重看 +1 次、复活软删除记录）
 *   listByUser —— 最近观看列表（JOIN hot_video 带出影片信息，只查 is_deleted=0）
 *   softDelete —— 软删除（UPDATE is_deleted=1，数据保留可恢复）
 */
public class WatchHistoryDao {

    private QueryRunner runner() {
        return new QueryRunner(DbUtil.getDataSource());
    }

    private static final BeanListHandler<WatchHistory> LIST_HANDLER =
            new BeanListHandler<>(WatchHistory.class, new BasicRowProcessor(new CompatBeanProcessor()));

    /**
     * 记录一次观看：命中唯一键 uk_user_video(user_id, video_id) 时不新增行，
     * 而是 watch_count+1、刷新最近线路/集数/时间，并把软删除标记翻回 0（删过又重看 = 复活）。
     */
    public void record(long userId, long videoId, String lineName, String episode) throws SQLException {
        String sql = "INSERT INTO watch_history (user_id, video_id, line_name, episode) VALUES (?, ?, ?, ?) " +
                     "ON DUPLICATE KEY UPDATE watch_count = watch_count + 1, " +
                     "line_name = VALUES(line_name), episode = VALUES(episode), " +
                     "is_deleted = 0, last_watched_at = NOW()";
        runner().update(sql, userId, videoId,
                lineName == null ? "" : lineName,
                episode == null ? "" : episode);
    }

    /**
     * 我的最近观看（时间倒序），JOIN 影片表带出片名/分类/海报/年份/评分。
     * 走索引 idx_user_deleted_time(user_id, is_deleted, last_watched_at)。
     */
    public List<WatchHistory> listByUser(long userId, int limit) throws SQLException {
        String sql = "SELECT h.id, h.user_id AS userId, h.video_id AS videoId, " +
                     "h.line_name AS lineName, h.episode, h.watch_count AS watchCount, " +
                     "h.last_watched_at AS lastWatchedAt, h.created_at AS createdAt, " +
                     "v.title, v.category, v.poster, v.`year`, v.rating " +
                     "FROM watch_history h JOIN hot_video v ON v.id = h.video_id " +
                     "WHERE h.user_id = ? AND h.is_deleted = 0 " +
                     "ORDER BY h.last_watched_at DESC LIMIT ?";
        return runner().query(sql, LIST_HANDLER, userId, limit);
    }

    /**
     * 软删除一条历史：只置 is_deleted=1，不物理删除。
     * 带 user_id 条件防止删别人的记录。
     * @return true = 确实删到了一条
     */
    public boolean softDelete(long userId, long historyId) throws SQLException {
        int rows = runner().update(
                "UPDATE watch_history SET is_deleted = 1 WHERE id = ? AND user_id = ? AND is_deleted = 0",
                historyId, userId);
        return rows > 0;
    }

    /** 软删除我的全部历史（一键清空） @return 删除条数 */
    public int softDeleteAll(long userId) throws SQLException {
        return runner().update(
                "UPDATE watch_history SET is_deleted = 1 WHERE user_id = ? AND is_deleted = 0", userId);
    }
}