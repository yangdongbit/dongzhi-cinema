import com.alibaba.druid.pool.DruidDataSourceFactory;
import com.dong.dao.UserRecommendDao;
import com.dong.dao.WatchHistoryDao;
import com.dong.entity.UserRecommend;
import com.dong.service.RecommendService;
import com.dong.util.DbUtil;
import com.dong.util.RedisUtil;
import org.apache.commons.dbutils.QueryRunner;

import javax.sql.DataSource;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * 真实链路验证：个性化推荐（首页版：固定6条 + 先补海报再落库 + 旧批次转 Redis 物理删 + 30分钟自动刷新）
 *   1) Redis 连通 + DAO：insert / deleteBatch / allBatches / listBatchAll
 *   2) Service：真调千问 Agent 生成 6 条，落库前海报应已补齐；
 *      旧批次应转存 Redis（recommend:archive:1:{batch}）且 MySQL 里物理删除
 *   3) 30 分钟刷新判定：刚生成完 dueForRefresh=false；把时间戳改老 → true
 *   4) 不感兴趣：软删 + Redis 黑名单
 * 跑完清理测试数据（MySQL + Redis 测试键）。
 */
public class RecommendTest {
    public static void main(String[] args) throws Exception {
        Properties props = new Properties();
        try (var in = RecommendTest.class.getClassLoader().getResourceAsStream("druid.properties")) {
            props.load(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
        }
        DataSource ds = DruidDataSourceFactory.createDataSource(props);
        Field f = DbUtil.class.getDeclaredField("dataSource");
        f.setAccessible(true);
        f.set(null, ds);
        QueryRunner qr = new QueryRunner(ds);
        RedisUtil.init();
        assertTrue(RedisUtil.available(), "本机 Redis 应可用（6379）");

        long uid = 1;
        UserRecommendDao dao = new UserRecommendDao();
        qr.update("DELETE FROM user_recommend WHERE user_id=?", uid);   // 干净起点

        // ---------- 1. DAO 手工链路 ----------
        UserRecommend r = new UserRecommend();
        r.setUserId(uid); r.setTitle("测试推荐片A"); r.setCategory("电影");
        r.setYear(2024); r.setRating(new BigDecimal("8.5")); r.setPoster("http://x/a.jpg");
        r.setReason("因为你看过了《狂飙》"); r.setBatchNo("20260101000000"); r.setSort(0);
        long id1 = dao.insert(r);
        assertTrue(id1 > 0, "insert 应返回行 id，实际=" + id1);
        assertTrue(dao.allBatches(uid).contains("20260101000000"), "allBatches 应含手工批次");
        assertTrue(dao.listBatchAll(uid, "20260101000000").size() == 1, "listBatchAll 应读到 1 条");
        System.out.println("[DAO] insert/allBatches/listBatchAll OK id=" + id1);

        // ---------- 2. Service 真调 Agent（固定6条，先补海报再落库） ----------
        WatchHistoryDao hDao = new WatchHistoryDao();
        boolean addedHistory = hDao.listByUser(uid, 5).isEmpty();
        if (addedHistory) hDao.record(uid, 64, "腾讯", "第1集");

        System.out.println("[Agent] 生成中（调千问 + 落库前补海报，约 1~2 分钟）…");
        long t0 = System.currentTimeMillis();
        Map<String, Object> data = RecommendService.generate(uid, 6);
        System.out.println("[Agent] 耗时 " + (System.currentTimeMillis() - t0) / 1000 + "s, saved=" + data.get("saved")
                + ", batchNo=" + data.get("batchNo"));
        String newBatch = (String) data.get("batchNo");
        @SuppressWarnings("unchecked")
        List<UserRecommend> recs = (List<UserRecommend>) data.get("list");
        assertTrue(recs.size() == 6, "固定 6 条，实际=" + recs.size());
        int withPoster = 0;
        for (UserRecommend x : recs) {
            boolean hasPoster = x.getPoster() != null && !x.getPoster().isBlank();
            if (hasPoster) withPoster++;
            System.out.println("  - 《" + x.getTitle() + "》 " + x.getCategory() + " " + x.getYear()
                    + " 海报=" + (hasPoster ? "OK" : "(空)") + " | " + x.getReason());
            assertTrue(x.getReason() != null && !x.getReason().isBlank(), "应有个性化理由");
        }
        assertTrue(withPoster == 6, "落库前海报应全补齐（6/6），实际=" + withPoster);

        // 旧批次（手工插的 20260101000000）应已转 Redis + MySQL 物理删除
        String archiveKey = "recommend:archive:" + uid + ":20260101000000";
        String archived = RedisUtil.get(archiveKey);
        assertTrue(archived != null && archived.contains("测试推荐片A"), "旧批次应转存 Redis：" + archiveKey);
        assertTrue(dao.listBatchAll(uid, "20260101000000").isEmpty(), "旧批次应从 MySQL 物理删除");
        System.out.println("[Archive] 旧批次转 Redis OK -> " + archiveKey + " (" + archived.length() + " 字符)");

        // ---------- 3. 30 分钟刷新判定 ----------
        assertTrue(RecommendService.lastGeneratedAt(uid) > 0, "生成时间戳应已记录");
        assertTrue(!RecommendService.dueForRefresh(uid), "刚生成完不应到期");
        RedisUtil.set("recommend:ts:" + uid, String.valueOf(System.currentTimeMillis() - 31L * 60 * 1000));
        assertTrue(RecommendService.dueForRefresh(uid), "时间戳改到 31 分钟前后应判定到期");
        RedisUtil.set("recommend:ts:" + uid, String.valueOf(System.currentTimeMillis()));
        System.out.println("[Timer] 30 分钟到期判定 OK");

        // ---------- 4. 不感兴趣 + Redis 黑名单 ----------
        UserRecommend first = recs.get(0);
        assertTrue(RecommendService.dislike(uid, first.getId()), "软删除应成功");
        var fromRedis = RedisUtil.smembers("recommend:dislike:" + uid);
        assertTrue(fromRedis != null && fromRedis.contains(first.getTitle()),
                "不感兴趣片名应进 Redis 黑名单，实际=" + fromRedis);
        assertTrue(RecommendService.dislikedTitles(uid).contains(first.getTitle()), "dislikedTitles 应含黑名单片");
        System.out.println("[Dislike] 软删 + Redis 黑名单 OK 《" + first.getTitle() + "》");

        Map<String, Object> readBack = RecommendService.list(uid, 20);
        assertTrue((Integer) readBack.get("total") == 5, "拉黑一条后 list 应为 5 条");
        assertTrue(readBack.containsKey("refreshing") && readBack.containsKey("nextRefreshIn"),
                "list 应带 refreshing/nextRefreshIn 字段");
        System.out.println("[Service] list 闭环 OK " + readBack.get("nextRefreshIn") + "s 后自动刷新");

        // ---------- 清理测试数据（MySQL + Redis） ----------
        int cleaned = qr.update("DELETE FROM user_recommend WHERE user_id=?", uid);
        if (addedHistory) qr.update("DELETE FROM watch_history WHERE user_id=? AND video_id=64", uid);
        RedisUtil.del(archiveKey);
        RedisUtil.del("recommend:ts:" + uid);
        RedisUtil.exec(j -> j.del("recommend:dislike:" + uid), 0L);
        for (UserRecommend x : recs) RedisUtil.del("poster:title:" + x.getTitle());
        System.out.println("清理测试推荐 " + cleaned + " 条 + Redis 测试键");
        RedisUtil.close();
        System.out.println("ALL RECOMMEND TESTS PASSED");
        System.exit(0);
    }

    static void assertTrue(boolean ok, String msg) {
        if (!ok) { System.err.println("FAIL: " + msg); System.exit(1); }
    }
}
