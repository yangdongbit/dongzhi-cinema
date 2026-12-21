package com.dong.dao;

import com.dong.entity.HotVideo;
import com.dong.util.CompatBeanProcessor;
import com.dong.util.DbUtil;
import org.apache.commons.dbutils.BasicRowProcessor;
import org.apache.commons.dbutils.QueryRunner;
import org.apache.commons.dbutils.handlers.BeanListHandler;
import org.apache.commons.dbutils.handlers.ScalarHandler;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;

/**
 * DAO 层：hot_video 热门影视表
 * 核心是 upsert：靠唯一索引 uk_title_category(title, category) 去重，
 * Agent 每次刷新榜单只更新评分/理由/排序，不会重复插入。
 */
public class HotVideoDao {

    /** 每次现建 QueryRunner，避免类加载时数据源还没初始化 */
    private QueryRunner runner() {
        return new QueryRunner(DbUtil.getDataSource());
    }

    private static final BeanListHandler<HotVideo> LIST_HANDLER =
            new BeanListHandler<>(HotVideo.class, new BasicRowProcessor(new CompatBeanProcessor()));

    private static final String COLS =
            "id, title, category, `year`, rating, reason, poster, sort, status, " +
            "created_at AS createdAt, updated_at AS updatedAt ";

    /**
     * 存在则更新、不存在则插入（MySQL 方言，命中唯一索引 uk_title_category）
     */
    public void upsert(HotVideo v) throws SQLException {
        String sql = "INSERT INTO hot_video (title, category, `year`, rating, reason, sort) " +
                     "VALUES (?, ?, ?, ?, ?, ?) " +
                     "ON DUPLICATE KEY UPDATE `year` = VALUES(`year`), rating = VALUES(rating), " +
                     "reason = VALUES(reason), sort = VALUES(sort), status = 1";
        runner().update(sql, v.getTitle(), v.getCategory(), v.getYear(), v.getRating(),
                v.getReason(), v.getSort());
    }

    /**
     * 用户播放过的影片入库：库里没有该片名才插入（排在榜单后面 sort=1000+），
     * 已存在则只补空字段（海报/年份/评分/简介），绝不覆盖 AI 榜单的评分和推荐理由。
     * @return 该影片的 id（新插入或已存在的），供观看历史表关联 video_id
     */
    public Long insertOrUpdateSearch(HotVideo v) throws SQLException {
        // 先按片名查（不带分类，避免同片分类变化时撞唯一索引产生重复行）
        Long id = runner().query("SELECT id FROM hot_video WHERE title = ? LIMIT 1",
                new ScalarHandler<>(), v.getTitle());
        if (id != null) {
            // 已存在：只补空字段，绝不覆盖 AI 榜单的评分/理由/海报
            runner().update(
                    "UPDATE hot_video SET " +
                    "poster = IF(poster IS NULL OR poster = '', ?, poster), " +
                    "`year` = IF(`year` IS NULL, ?, `year`), " +
                    "rating = IF(rating IS NULL, ?, rating), " +
                    "reason = IF(reason IS NULL OR reason = '', ?, reason), " +
                    "status = 1 WHERE id = ?",
                    v.getPoster(), v.getYear(), v.getRating(), v.getReason(), id);
            return id;
        }
        runner().update(
                "INSERT INTO hot_video (title, category, `year`, rating, reason, poster, sort) VALUES (?, ?, ?, ?, ?, ?, ?)",
                v.getTitle(), v.getCategory(), v.getYear(), v.getRating(),
                v.getReason(), v.getPoster(), v.getSort());
        // 回查新插入的 id（连接池下用 LAST_INSERT_ID() 不可靠，按唯一片名查最稳）
        return runner().query("SELECT id FROM hot_video WHERE title = ? LIMIT 1",
                new ScalarHandler<>(), v.getTitle());
    }

    /** 查上架的热门榜单：category 为空查全部，否则按分类过滤；按 sort 升序 */
    public List<HotVideo> listTop(String category, int limit) throws SQLException {
        if (category == null || category.isBlank()) {
            return runner().query(
                    "SELECT " + COLS + "FROM hot_video WHERE status = 1 ORDER BY sort ASC, rating DESC LIMIT ?",
                    LIST_HANDLER, limit);
        }
        return runner().query(
                "SELECT " + COLS + "FROM hot_video WHERE status = 1 AND category = ? ORDER BY sort ASC, rating DESC LIMIT ?",
                LIST_HANDLER, category, limit);
    }

    /**
     * 随机抽 limit 部上架影片（首页热门推荐用）：ORDER BY RAND() 每次请求结果都不同。
     * 有海报的排前面（保证首页两行卡片封面齐全），同为有海报/无海报内部再随机。
     * hot_video 表只有几十~几百行，RAND() 全表排序开销可忽略。
     */
    public List<HotVideo> listRandom(int limit) throws SQLException {
        return runner().query(
                "SELECT " + COLS + "FROM hot_video WHERE status = 1 " +
                "ORDER BY (poster IS NULL OR poster = '') ASC, RAND() LIMIT ?",
                LIST_HANDLER, limit);
    }

    /** 按 id 查一部影片（回填推荐关联时用规整后的片名） */
    public HotVideo getById(long id) throws SQLException {
        List<HotVideo> list = runner().query(
                "SELECT " + COLS + "FROM hot_video WHERE id = ?", LIST_HANDLER, id);
        return list.isEmpty() ? null : list.get(0);
    }

    /** 按片名查 id（评论接口用：播放页只有片名，没播过的片还没入库时返回 null） */
    public Long idByTitle(String title) throws SQLException {
        return runner().query("SELECT id FROM hot_video WHERE title = ? LIMIT 1",
                new ScalarHandler<>(), title);
    }

    /**
     * 上游不可用时的本地兜底搜索：片名互相包含即匹配
     * （搜 "流浪地球2" 也能命中库里的 "流浪地球"，反之亦然）。
     */
    public List<HotVideo> searchByTitle(String keyword, int limit) throws SQLException {
        return runner().query(
                "SELECT " + COLS + "FROM hot_video WHERE status = 1 " +
                "AND (title LIKE CONCAT('%', ?, '%') OR ? LIKE CONCAT('%', title, '%')) " +
                "ORDER BY sort ASC, rating DESC LIMIT ?",
                LIST_HANDLER, keyword, keyword, limit);
    }

    /** 按 id 补海报 URL（海报刷新接口用） */
    public void updatePoster(long id, String poster) throws SQLException {
        runner().update("UPDATE hot_video SET poster = ? WHERE id = ?", poster, id);
    }

    /** 全库分类统计（随机推荐模式下分类条用真实全量统计，而不是抽样统计） */
    public List<java.util.Map<String, Object>> countByCategory() throws SQLException {
        return runner().query(
                "SELECT category AS name, COUNT(*) AS count FROM hot_video " +
                "WHERE status = 1 GROUP BY category ORDER BY count DESC",
                new org.apache.commons.dbutils.handlers.MapListHandler());
    }

    /** 表里已上架的总条数（判断要不要首次自动生成） */
    public long count() throws SQLException {
        Long n = runner().query("SELECT COUNT(*) FROM hot_video WHERE status = 1", new ScalarHandler<>());
        return n == null ? 0 : n;
    }

    /** 工具方法：把 AI 给的评分数字规整成 0.0~10.0 的 BigDecimal，非法返回 null */
    public static BigDecimal toRating(Object score) {
        if (score == null) return null;
        try {
            BigDecimal r = new BigDecimal(String.valueOf(score));
            if (r.compareTo(BigDecimal.ZERO) < 0) return null;
            if (r.compareTo(BigDecimal.TEN) > 0) r = BigDecimal.TEN;
            return r.setScale(1, java.math.RoundingMode.HALF_UP);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
