package com.dong.dao;

import com.dong.entity.UserRecommend;
import com.dong.util.CompatBeanProcessor;
import com.dong.util.DbUtil;
import org.apache.commons.dbutils.BasicRowProcessor;
import org.apache.commons.dbutils.QueryRunner;
import org.apache.commons.dbutils.handlers.BeanListHandler;
import org.apache.commons.dbutils.handlers.ScalarHandler;

import java.sql.SQLException;
import java.util.List;

/**
 * DAO 层：user_recommend 用户个性化推荐表
 *   upsert         —— Agent 生成一条推荐落库（唯一键 uk_user_title_category 去重：
 *                     重复推荐只刷新批次/理由/排序；"不感兴趣"过的片不再复活）
 *   listLatest     —— 取该用户最新批次的推荐列表（LEFT JOIN hot_video 补 video_id/海报）
 *   softDelete     —— 不感兴趣（软删除）
 *   backfillVideoId—— 影片播放入库后，把同名推荐的 video_id 回填
 */
public class UserRecommendDao {

    private QueryRunner runner() {
        return new QueryRunner(DbUtil.getDataSource());
    }

    private static final BeanListHandler<UserRecommend> LIST_HANDLER =
            new BeanListHandler<>(UserRecommend.class, new BasicRowProcessor(new CompatBeanProcessor()));

    /**
     * 存在则更新、不存在则插入（命中唯一键 uk_user_title_category）。
     * 注意 is_deleted 不重置：用户点过"不感兴趣"的片，Agent 下次再推也不复活，
     * 只更新批次号等信息（列表查询已过滤 is_deleted=1，不会展示出来）。
     */
    public void upsert(UserRecommend r) throws SQLException {
        String sql = "INSERT INTO user_recommend (user_id, video_id, title, category, `year`, rating, poster, reason, batch_no, sort) " +
                     "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
                     "ON DUPLICATE KEY UPDATE video_id = VALUES(video_id), `year` = VALUES(`year`), " +
                     "rating = VALUES(rating), poster = IF(VALUES(poster) = '', poster, VALUES(poster)), " +
                     "reason = VALUES(reason), batch_no = VALUES(batch_no), sort = VALUES(sort)";
        runner().update(sql, r.getUserId(), r.getVideoId(), r.getTitle(), r.getCategory(),
                r.getYear(), r.getRating(), r.getPoster() == null ? "" : r.getPoster(),
                r.getReason(), r.getBatchNo(), r.getSort());
    }

    /**
     * 纯插入一条推荐（新流程用：海报在内存里补齐后才落库，正常不会撞唯一键）。
     * 撞唯一键（同用户同片名同类别的旧批次残留，比如归档 Redis 失败留下的）时改为更新到新批次。
     * @return 插入/更新后的行 id；失败返回 -1
     */
    public long insert(UserRecommend r) throws SQLException {
        String sql = "INSERT INTO user_recommend (user_id, video_id, title, category, `year`, rating, poster, reason, batch_no, sort) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try {
            runner().update(sql,
                    r.getUserId(), r.getVideoId(), r.getTitle(), r.getCategory(), r.getYear(),
                    r.getRating(), r.getPoster() == null ? "" : r.getPoster(), r.getReason(), r.getBatchNo(), r.getSort());
            Long id = runner().query(
                    "SELECT id FROM user_recommend WHERE user_id=? AND title=? AND category=?",
                    new ScalarHandler<>(), r.getUserId(), r.getTitle(), r.getCategory());
            return id == null ? -1 : id;
        } catch (SQLException dup) {
            // 唯一键冲突：同片旧批次残留 → 改更新（挪到新批次；海报非空才覆盖）
            // is_deleted 不动：点过"不感兴趣"的片不复活
            runner().update(
                    "UPDATE user_recommend SET batch_no=?, sort=?, reason=?, video_id=COALESCE(?, video_id), "
                    + "poster=IF(?<>'', ?, poster), `year`=?, rating=? "
                    + "WHERE user_id=? AND title=? AND category=?",
                    r.getBatchNo(), r.getSort(), r.getReason(), r.getVideoId(),
                    r.getPoster() == null ? "" : r.getPoster(), r.getPoster() == null ? "" : r.getPoster(),
                    r.getYear(), r.getRating(), r.getUserId(), r.getTitle(), r.getCategory());
            Long id = runner().query(
                    "SELECT id FROM user_recommend WHERE user_id=? AND title=? AND category=?",
                    new ScalarHandler<>(), r.getUserId(), r.getTitle(), r.getCategory());
            return id == null ? -1 : id;
        }
    }

    /**
     * 物理删除该用户指定批次的全部记录（新批次落库后调用；内容已转存 Redis 缓存）。
     * @return 删除行数
     */
    public int deleteBatch(long userId, String batchNo) throws SQLException {
        return runner().update("DELETE FROM user_recommend WHERE user_id=? AND batch_no=?", userId, batchNo);
    }

    /** 该用户全部批次号（归档旧批次用，含软删除行） */
    public List<String> allBatches(long userId) throws SQLException {
        return runner().query(
                "SELECT DISTINCT batch_no FROM user_recommend WHERE user_id=?",
                new org.apache.commons.dbutils.handlers.ColumnListHandler<>(), userId);
    }

    /** 指定批次全部记录（含软删除，归档 Redis 时保留完整信息） */
    public List<UserRecommend> listBatchAll(long userId, String batchNo) throws SQLException {
        String sql = "SELECT r.id, r.user_id AS userId, r.video_id AS videoId, r.title, r.category, " +
                     "r.`year`, r.rating, r.poster, r.reason, r.batch_no AS batchNo, r.sort, r.is_deleted AS isDeleted, " +
                     "r.created_at AS createdAt, r.updated_at AS updatedAt " +
                     "FROM user_recommend r WHERE r.user_id=? AND r.batch_no=? ORDER BY r.sort ASC";
        return runner().query(sql, LIST_HANDLER, userId, batchNo);
    }

    /** 有过推荐记录的所有用户 id（30 分钟定时器扫描用） */
    public List<Long> allUsers() throws SQLException {
        return runner().query("SELECT DISTINCT user_id FROM user_recommend", rs -> {
            List<Long> ids = new java.util.ArrayList<>();
            while (rs.next()) ids.add(rs.getLong(1));
            return ids;
        });
    }

    /** 该用户最近一次推荐的批次号（没有推荐过返回 null） */
    public String latestBatch(long userId) throws SQLException {
        return runner().query(
                "SELECT MAX(batch_no) FROM user_recommend WHERE user_id = ? AND is_deleted = 0",
                new ScalarHandler<>(), userId);
    }

    /**
     * 最新批次的推荐列表：LEFT JOIN hot_video 按片名补 video_id 和最新海报
     * （推荐生成时可能还没入库，之后任何用户播放入库了这里自动关联上）。
     * 走索引 idx_user_batch(user_id, batch_no, is_deleted, sort)。
     */
    public List<UserRecommend> listLatest(long userId, String batchNo, int limit) throws SQLException {
        String sql = "SELECT r.id, r.user_id AS userId, r.video_id AS videoId, r.title, r.category, " +
                     "r.`year`, r.rating, r.reason, r.batch_no AS batchNo, r.sort, " +
                     "IF(r.poster IS NULL OR r.poster = '', IFNULL(v.poster, ''), r.poster) AS poster, " +
                     "r.created_at AS createdAt, r.updated_at AS updatedAt " +
                     "FROM user_recommend r LEFT JOIN hot_video v ON v.title = r.title " +
                     "WHERE r.user_id = ? AND r.batch_no = ? AND r.is_deleted = 0 " +
                     "ORDER BY r.sort ASC LIMIT ?";
        return runner().query(sql, LIST_HANDLER, userId, batchNo, limit);
    }

    /** 该用户点过"不感兴趣"的片名（Agent 下次生成时排除，避免推了又被过滤成空批次） */
    public List<String> dislikedTitles(long userId) throws SQLException {
        return runner().query(
                "SELECT title FROM user_recommend WHERE user_id = ? AND is_deleted = 1",
                new org.apache.commons.dbutils.handlers.ColumnListHandler<>(), userId);
    }

    /** 不感兴趣：软删除一条推荐（带 user_id 防止删别人的） @return true=删到了 */
    public boolean softDelete(long userId, long recommendId) throws SQLException {
        int rows = runner().update(
                "UPDATE user_recommend SET is_deleted = 1 WHERE id = ? AND user_id = ? AND is_deleted = 0",
                recommendId, userId);
        return rows > 0;
    }

    /**
     * 海报为空、需要补齐的推荐记录（跨用户按片名去重，取最小 id）。
     * JOIN hot_video：库里已有海报的直接复用，不用再去上游搜。
     */
    public List<UserRecommend> listMissingPoster(int limit) throws SQLException {
        String sql = "SELECT MIN(r.id) AS id, r.title, IFNULL(v.poster, '') AS poster " +
                     "FROM user_recommend r LEFT JOIN hot_video v ON v.title = r.title " +
                     "WHERE (r.poster IS NULL OR r.poster = '') AND r.is_deleted = 0 " +
                     "GROUP BY r.title, v.poster ORDER BY MIN(r.id) LIMIT ?";
        return runner().query(sql, LIST_HANDLER, limit);
    }

    /** 按片名给所有用户补海报（只补空的，不覆盖已有） @return 更新条数 */
    public int updatePosterByTitle(String title, String poster) throws SQLException {
        return runner().update(
                "UPDATE user_recommend SET poster = ? WHERE title = ? AND (poster IS NULL OR poster = '')",
                poster, title);
    }

    /**
     * 播放入库后回填：该影片之前被推荐过但 video_id 是空的，补上关联。
     * （所有用户的推荐都回填，不只当前用户；列表 JOIN 已兜底，这里是让数据完整）
     * @return 回填条数
     */
    public int backfillVideoId(String title, long videoId) throws SQLException {
        return runner().update(
                "UPDATE user_recommend SET video_id = ? WHERE title = ? AND video_id IS NULL",
                videoId, title);
    }
}