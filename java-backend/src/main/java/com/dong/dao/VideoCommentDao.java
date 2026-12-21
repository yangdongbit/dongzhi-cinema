package com.dong.dao;

import com.dong.entity.VideoComment;
import com.dong.util.CompatBeanProcessor;
import com.dong.util.DbUtil;
import org.apache.commons.dbutils.BasicRowProcessor;
import org.apache.commons.dbutils.QueryRunner;
import org.apache.commons.dbutils.handlers.BeanHandler;
import org.apache.commons.dbutils.handlers.BeanListHandler;
import org.apache.commons.dbutils.handlers.ScalarHandler;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/**
 * DAO 层：video_comment 电影评论表 + video_comment_like 点赞表
 *   insert     —— 发评论/回复（images 存 JSON 数组字符串，路径由上传接口生成）
 *   listByVideo—— 一部片的全部评论（JOIN user 带昵称头像，JOIN 被回复人昵称）
 *   getById    —— 按 id 查一条（删除/回复时校验归属）
 *   delete     —— 物理删除本人评论（连带回复、点赞记录）
 *   like/unlike—— 点赞/取消赞（uk_comment_user 防重复），like_count 同步增减
 */
public class VideoCommentDao {

    private QueryRunner runner() {
        return new QueryRunner(DbUtil.getDataSource());
    }

    private static final BeanListHandler<VideoComment> LIST_HANDLER =
            new BeanListHandler<>(VideoComment.class, new BasicRowProcessor(new CompatBeanProcessor()));
    private static final BeanHandler<VideoComment> BEAN_HANDLER =
            new BeanHandler<>(VideoComment.class, new BasicRowProcessor(new CompatBeanProcessor()));

    /** 公共 SELECT：images JSON 列取成字符串（imagesJson），Service 再解析成数组 */
    private static final String SELECT_BASE =
            "SELECT c.id, c.user_id AS userId, c.video_id AS videoId, c.content, " +
            "CAST(c.images AS CHAR) AS imagesJson, c.score, c.parent_id AS parentId, " +
            "c.reply_user_id AS replyUserId, c.like_count AS likeCount, c.created_at AS createdAt, " +
            "u.nickname, u.avatar, ru.nickname AS replyNickname " +
            "FROM video_comment c " +
            "JOIN user u ON u.id = c.user_id " +
            "LEFT JOIN user ru ON ru.id = c.reply_user_id ";

    /** 插入一条评论/回复，返回自增 id。imagesJson 形如 ["/upload/comment/a.jpg"]，无图传 null */
    public long insert(long userId, long videoId, String content, String imagesJson,
                       BigDecimal score, long parentId, Long replyUserId) throws SQLException {
        String sql = "INSERT INTO video_comment (user_id, video_id, content, images, score, parent_id, reply_user_id) " +
                     "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = DbUtil.getConnection()) {
            QueryRunner r = new QueryRunner();
            r.update(conn, sql, userId, videoId, content, imagesJson, score, parentId, replyUserId);
            // LAST_INSERT_ID() 是 BIGINT UNSIGNED，驱动映射成 BigInteger，用 Number 统一取
            Number id = r.query(conn, "SELECT LAST_INSERT_ID()", new ScalarHandler<>());
            return id == null ? -1 : id.longValue();
        }
    }

    /** 一部片的全部评论（含回复），时间正序；走索引 idx_video_time */
    public List<VideoComment> listByVideo(long videoId) throws SQLException {
        return runner().query(SELECT_BASE + "WHERE c.video_id = ? ORDER BY c.created_at ASC, c.id ASC",
                LIST_HANDLER, videoId);
    }

    /** 按 id 查一条（带评论人信息） */
    public VideoComment getById(long id) throws SQLException {
        return runner().query(SELECT_BASE + "WHERE c.id = ?", BEAN_HANDLER, id);
    }

    /**
     * 「我的评论」：本人全部评论（含回复），JOIN hot_video 带片名/海报，新的在前。
     * 影片可能被删库（hot_video 物理删除），所以用 LEFT JOIN，片名空时前端显示「影片已下架」。
     */
    public List<VideoComment> listByUser(long userId) throws SQLException {
        return runner().query(
                "SELECT c.id, c.user_id AS userId, c.video_id AS videoId, c.content, " +
                "CAST(c.images AS CHAR) AS imagesJson, c.score, c.parent_id AS parentId, " +
                "c.reply_user_id AS replyUserId, c.like_count AS likeCount, c.created_at AS createdAt, " +
                "u.nickname, u.avatar, ru.nickname AS replyNickname, " +
                "v.title AS videoTitle, v.poster AS videoPoster " +
                "FROM video_comment c " +
                "JOIN user u ON u.id = c.user_id " +
                "LEFT JOIN user ru ON ru.id = c.reply_user_id " +
                "LEFT JOIN hot_video v ON v.id = c.video_id " +
                "WHERE c.user_id = ? ORDER BY c.created_at DESC, c.id DESC",
                LIST_HANDLER, userId);
    }

    /**
     * 删除前取图：这条评论 + 它全部回复的 images JSON 字符串（含 null）。
     * Service 解析出路径后逐个删磁盘文件。
     */
    public List<String> imagesJsonOfWithReplies(long commentId) throws SQLException {
        return runner().query(
                "SELECT CAST(images AS CHAR) FROM video_comment WHERE id = ? OR parent_id = ?",
                new org.apache.commons.dbutils.handlers.ColumnListHandler<String>(), commentId, commentId);
    }

    /** 当前登录用户对这部片里哪些评论点过赞（一次查出，前端高亮用） */
    public List<Long> likedIds(long videoId, long userId) throws SQLException {
        return runner().query(
                "SELECT l.comment_id FROM video_comment_like l " +
                "JOIN video_comment c ON c.id = l.comment_id " +
                "WHERE c.video_id = ? AND l.user_id = ?",
                new org.apache.commons.dbutils.handlers.ColumnListHandler<Long>(), videoId, userId);
    }

    /**
     * 物理删除本人一条评论：连带删它的所有回复、相关点赞记录。
     * 用事务保证三张表一致；带 user_id 条件防止删别人的评论。
     * @return true = 确实删到了
     */
    public boolean delete(long userId, long commentId) throws SQLException {
        try (Connection conn = DbUtil.getConnection()) {
            boolean auto = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                QueryRunner r = new QueryRunner();
                int rows = r.update(conn,
                        "DELETE FROM video_comment WHERE id = ? AND user_id = ?", commentId, userId);
                if (rows > 0) {
                    // 该评论收到的赞 + 它的回复收到的赞
                    r.update(conn, "DELETE FROM video_comment_like WHERE comment_id = ? " +
                            "OR comment_id IN (SELECT id FROM (SELECT id FROM video_comment WHERE parent_id = ?) t)",
                            commentId, commentId);
                    // 它的回复
                    r.update(conn, "DELETE FROM video_comment WHERE parent_id = ?", commentId);
                }
                conn.commit();
                return rows > 0;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(auto);
            }
        }
    }

    /**
     * 点赞（幂等）：插入点赞记录撞唯一键 uk_comment_user 就忽略，
     * 只有真插入成功才 like_count+1。
     * @return true = 本次新增点赞；false = 之前已点过
     */
    public boolean like(long commentId, long userId) throws SQLException {
        try (Connection conn = DbUtil.getConnection()) {
            boolean auto = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                QueryRunner r = new QueryRunner();
                int rows = r.update(conn,
                        "INSERT IGNORE INTO video_comment_like (comment_id, user_id) VALUES (?, ?)",
                        commentId, userId);
                if (rows > 0) {
                    r.update(conn, "UPDATE video_comment SET like_count = like_count + 1 WHERE id = ?", commentId);
                }
                conn.commit();
                return rows > 0;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(auto);
            }
        }
    }

    /**
     * 取消点赞：删点赞记录，删到了才 like_count-1（不低于 0）。
     * @return true = 本次取消了点赞；false = 本来就没点过
     */
    public boolean unlike(long commentId, long userId) throws SQLException {
        try (Connection conn = DbUtil.getConnection()) {
            boolean auto = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                QueryRunner r = new QueryRunner();
                int rows = r.update(conn,
                        "DELETE FROM video_comment_like WHERE comment_id = ? AND user_id = ?", commentId, userId);
                if (rows > 0) {
                    r.update(conn, "UPDATE video_comment SET like_count = GREATEST(like_count - 1, 0) WHERE id = ?", commentId);
                }
                conn.commit();
                return rows > 0;
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(auto);
            }
        }
    }

    /** 一部片的评论总数（含回复） */
    public int countByVideo(long videoId) throws SQLException {
        Long n = runner().query("SELECT COUNT(*) FROM video_comment WHERE video_id = ?", new ScalarHandler<>(), videoId);
        return n == null ? 0 : n.intValue();
    }
}
