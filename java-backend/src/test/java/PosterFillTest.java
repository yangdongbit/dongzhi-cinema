import com.alibaba.druid.pool.DruidDataSourceFactory;
import com.dong.dao.UserRecommendDao;
import com.dong.entity.UserRecommend;
import com.dong.service.RecommendService;
import com.dong.service.XbyService;
import com.dong.util.DbUtil;
import org.apache.commons.dbutils.QueryRunner;

import javax.sql.DataSource;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * 真实链路验证：推荐海报补齐
 *   1) 插一条海报为空的测试推荐（片名取库里真实影片之外的片，验证走小北云搜索抓海报）
 *   2) XbyService.findPoster 直接搜一部片验证上游可用
 *   3) RecommendService.refreshPosters 走完整补齐链路（JOIN 复用 + 上游搜索 + 按片名批量更新）
 *   4) posterStatus pending 归零校验；跑完只清理测试数据，真实推荐的海报保留
 */
public class PosterFillTest {
    public static void main(String[] args) throws Exception {
        Properties props = new Properties();
        try (var in = PosterFillTest.class.getClassLoader().getResourceAsStream("druid.properties")) {
            props.load(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
        }
        DataSource ds = DruidDataSourceFactory.createDataSource(props);
        Field f = DbUtil.class.getDeclaredField("dataSource");
        f.setAccessible(true);
        f.set(null, ds);
        QueryRunner qr = new QueryRunner(ds);

        long uid = 1;
        UserRecommendDao dao = new UserRecommendDao();

        // ---------- 1. 直接验证 findPoster（真实调小北云） ----------
        long t0 = System.currentTimeMillis();
        String pic = XbyService.findPoster("流浪地球");
        assertTrue(!pic.isEmpty(), "findPoster(流浪地球) 应抓到海报");
        assertTrue(pic.startsWith("http"), "海报应是完整 URL，实际=" + pic);
        System.out.println("[Xby] findPoster(流浪地球) " + (System.currentTimeMillis() - t0) / 1000
                + "s -> " + pic);

        // ---------- 2. 插测试推荐（空海报，片名真实存在但不在 hot_video） ----------
        String testBatch = "20260101999999";
        UserRecommend r = new UserRecommend();
        r.setUserId(uid); r.setTitle("流浪地球"); r.setCategory("电影");
        r.setPoster(""); r.setReason("海报补齐测试"); r.setBatchNo(testBatch); r.setSort(0);
        dao.upsert(r);
        List<UserRecommend> before = dao.listLatest(uid, testBatch, 10);
        assertTrue(before.size() == 1 && (before.get(0).getPoster() == null || before.get(0).getPoster().isBlank()),
                "测试推荐插入后海报应为空（hot_video 里不该有流浪地球）");
        System.out.println("[DAO] 测试推荐已插入（空海报）");

        // ---------- 3. 走 Service 补齐链路 ----------
        Map<String, Object> res = RecommendService.refreshPosters(uid, testBatch);
        System.out.println("[Service] refreshPosters -> " + res);
        Map<String, Object> status = RecommendService.posterStatus(uid, testBatch);
        assertTrue((Integer) status.get("pending") == 0, "补完后 pending 应为 0，实际=" + status);
        assertTrue(!(Boolean) status.get("running"), "补完后 running 应为 false");
        List<UserRecommend> after = dao.listLatest(uid, testBatch, 10);
        assertTrue(after.get(0).getPoster() != null && !after.get(0).getPoster().isBlank(),
                "补完后测试推荐海报应非空");
        System.out.println("[Service] 补齐后海报=" + after.get(0).getPoster());

        // ---------- 4. 真实最新批次也过一遍（有缺就补，没有就秒回） ----------
        String realBatch = dao.latestBatch(uid);
        if (realBatch != null && !realBatch.equals(testBatch)) {
            Map<String, Object> rs = RecommendService.refreshPosters(uid, realBatch);
            System.out.println("[Service] 真实批次 " + realBatch + " -> " + rs);
            for (UserRecommend x : dao.listLatest(uid, realBatch, 50)) {
                System.out.println("  - 《" + x.getTitle() + "》 poster="
                        + (x.getPoster() == null || x.getPoster().isBlank() ? "(空)" : x.getPoster()));
            }
        }

        // ---------- 清理测试数据（只删测试批次那条；真实推荐海报保留） ----------
        int cleaned = qr.update("DELETE FROM user_recommend WHERE user_id=? AND batch_no=?", uid, testBatch);
        System.out.println("清理测试推荐 " + cleaned + " 条");
        System.out.println("ALL POSTER TESTS PASSED");
        System.exit(0);
    }

    static void assertTrue(boolean ok, String msg) {
        if (!ok) { System.err.println("FAIL: " + msg); System.exit(1); }
    }
}