import com.dong.service.HotVideoService;
import com.dong.util.DbUtil;

/** 实测：Agent 真实生成榜单 -> 写入 hot_video 表 -> 读回核对 */
public class HotAgentTest {
    public static void main(String[] args) throws Exception {
        DbUtil.init();
        System.out.println("== 开始让 Agent 生成热门榜单（大模型响应需要一些时间）==");
        long t = System.currentTimeMillis();
        int saved = HotVideoService.refresh("all", 12);
        System.out.println("== 入库条数: " + saved + "，耗时 " + (System.currentTimeMillis() - t) / 1000 + "s ==");
        System.out.println("== 从数据库读回 ==");
        HotVideoService.list(null, 20).forEach(v ->
                System.out.println(v.getSort() + " | " + v.getTitle() + " | " + v.getCategory()
                        + " | " + v.getYear() + " | " + v.getRating() + " | " + v.getReason()));
        System.exit(0); // Druid 有常驻线程，显式退出
    }
}
