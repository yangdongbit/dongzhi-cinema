import com.alibaba.druid.pool.DruidDataSourceFactory;
import com.dong.dao.WatchHistoryDao;
import com.dong.entity.WatchHistory;
import com.dong.util.DbUtil;

import javax.sql.DataSource;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Properties;

/**
 * 临时验证：WatchHistoryDao 的真实 Java 链路（record → list → softDelete → 复活）
 * 用反射把 Druid 数据源塞进 DbUtil（模拟 AppInitListener），跑完自动清理测试数据。
 */
public class DaoTest {
    public static void main(String[] args) throws Exception {
        Properties props = new Properties();
        try (var in = DaoTest.class.getClassLoader().getResourceAsStream("druid.properties")) {
            props.load(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
        }
        DataSource ds = DruidDataSourceFactory.createDataSource(props);
        Field f = DbUtil.class.getDeclaredField("dataSource");
        f.setAccessible(true);
        f.set(null, ds);

        WatchHistoryDao dao = new WatchHistoryDao();
        long uid = 1, vid = 64; // 库里的真实用户 / 「狂飙」

        dao.record(uid, vid, "腾讯", "第1集");
        dao.record(uid, vid, "极速M3U8", "第5集");
        List<WatchHistory> list = dao.listByUser(uid, 10);
        WatchHistory h = list.get(0);
        System.out.println("两次观看后: count=" + h.getWatchCount() + " line=" + h.getLineName()
                + " ep=" + h.getEpisode() + " title=" + h.getTitle() + " category=" + h.getCategory()
                + " poster=" + (h.getPoster() != null && !h.getPoster().isEmpty() ? "有" : "无")
                + " lastAt=" + h.getLastWatchedAt());
        assertTrue(h.getWatchCount() == 2, "count 应为 2");
        assertTrue("狂飙".equals(h.getTitle()), "JOIN 应带出片名");

        boolean deleted = dao.softDelete(uid, h.getId());
        assertTrue(deleted, "软删除应成功");
        assertTrue(dao.listByUser(uid, 10).isEmpty(), "删除后列表应为空");
        assertTrue(!dao.softDelete(uid, h.getId()), "重复删除应返回 false");
        assertTrue(!dao.softDelete(999, h.getId()), "不能删别人的记录");

        dao.record(uid, vid, "腾讯", "第6集"); // 删过又重看 → 复活
        h = dao.listByUser(uid, 10).get(0);
        assertTrue(h.getWatchCount() == 3 && "第6集".equals(h.getEpisode()), "应复活且 count=3");
        System.out.println("复活后: count=" + h.getWatchCount() + " ep=" + h.getEpisode());

        int n = dao.softDeleteAll(uid);
        assertTrue(n == 1 && dao.listByUser(uid, 10).isEmpty(), "清空应生效");
        System.out.println("清空: deleted=" + n);

        // 物理清理本次测试数据（仅限测试行）
        new org.apache.commons.dbutils.QueryRunner(ds)
                .update("DELETE FROM watch_history WHERE user_id=? AND video_id=?", uid, vid);
        System.out.println("ALL DAO TESTS PASSED");
        System.exit(0);
    }

    static void assertTrue(boolean ok, String msg) {
        if (!ok) { System.err.println("FAIL: " + msg); System.exit(1); }
    }
}