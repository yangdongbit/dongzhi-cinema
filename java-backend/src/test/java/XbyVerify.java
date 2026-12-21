import com.dong.util.XbyCrypto;
import com.dong.service.XbyService;
import com.dong.util.DbUtil;
import com.dong.dao.HotVideoDao;
import com.dong.entity.HotVideo;
import com.fasterxml.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 验证程序（不进 war）：
 *  step1 cross  : 与 Python 交叉验证加解密（双向）
 *  step2 search : 真实搜索一次（四步授权握手）+ 播放地址生成
 *  step3 poster : 给 hot_video 表所有缺海报的影片补海报并入库
 */
public class XbyVerify {
    public static void main(String[] args) throws Exception {
        String step = args.length > 0 ? args[0] : "cross";
        switch (step) {
            case "cross" -> cross();
            case "search" -> search();
            case "poster" -> poster();
            default -> System.out.println("unknown step");
        }
    }

    private static String py(String mode, String input) throws Exception {
        Process p = new ProcessBuilder(
                "D:\\张家界学院\\java\\期末项目\\.verify-venv\\Scripts\\python.exe",
                "D:\\张家界学院\\java\\期末项目\\.verify\\roundtrip.py", mode)
                .redirectErrorStream(false).start();
        p.getOutputStream().write(input.getBytes(StandardCharsets.UTF_8));
        p.getOutputStream().close();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        String err = new String(p.getErrorStream().readAllBytes(), StandardCharsets.UTF_8).trim();
        int code = p.waitFor();
        if (code != 0) throw new IllegalStateException("Python 失败: " + err);
        return out;
    }

    private static void cross() throws Exception {
        String json = "{\"action\":\"search\",\"wd\":\"哪吒之魔童闹海\",\"pg\":1,\"n\":123,\"ok\":true}";
        // Java 加密 -> Python 解密
        String enc = XbyCrypto.encryptPayload(json);
        String dec = py("dec", enc);
        JsonNode a = new com.fasterxml.jackson.databind.ObjectMapper().readTree(json);
        JsonNode b = new com.fasterxml.jackson.databind.ObjectMapper().readTree(dec);
        if (!a.equals(b)) throw new IllegalStateException("Java->Python 不一致: " + dec);
        System.out.println("[1] Java加密 -> Python解密 一致 OK");
        // Python 加密 -> Java 解密
        String enc2 = py("enc", json);
        JsonNode c = XbyCrypto.decryptPayload(enc2);
        if (!a.equals(c)) throw new IllegalStateException("Python->Java 不一致: " + c);
        System.out.println("[2] Python加密 -> Java解密 一致 OK");
        // 播放令牌自加密后长度合理
        String token = XbyCrypto.encryptPlayToken("https://example.com/index.m3u8");
        System.out.println("[3] v2 播放令牌生成 OK, 长度=" + token.length());
    }

    private static void search() throws Exception {
        long t0 = System.currentTimeMillis();
        JsonNode result = XbyService.search("哪吒之魔童闹海", "main", 1);
        JsonNode list = result.path("list");
        System.out.println("搜索耗时 " + (System.currentTimeMillis() - t0) / 1000 + "s, total="
                + result.path("total").asInt() + ", 本页 " + list.size() + " 条");
        if (list.isEmpty()) throw new IllegalStateException("搜索结果为空");
        JsonNode first = list.get(0);
        System.out.println("第一条: " + first.path("vod_name").asText() + " | 封面: "
                + XbyService.normalizePic(first.path("vod_pic").asText("")));
        var platforms = XbyService.parsePlatforms(first);
        if (!platforms.isEmpty()) {
            var p0 = platforms.get(0);
            @SuppressWarnings("unchecked")
            var eps = (List<java.util.Map<String, String>>) p0.get("episodes");
            String play = XbyService.buildPlayUrl(eps.get(0).get("url"), (String) p0.get("platform"), "main");
            System.out.println("线路 " + p0.get("platform") + " 共 " + eps.size() + " 集, 播放地址前80字: "
                    + play.substring(0, Math.min(80, play.length())));
        }
    }

    private static void poster() throws Exception {
        DbUtil.init();
        HotVideoDao dao = new HotVideoDao();
        List<HotVideo> all = dao.listTop(null, 50);
        int updated = 0;
        for (HotVideo v : all) {
            if (v.getPoster() != null && !v.getPoster().isBlank()) { System.out.println("跳过(已有): " + v.getTitle()); continue; }
            try {
                String pic = "";
                for (String source : new String[]{"main", "backup"}) {
                    JsonNode r = XbyService.search(v.getTitle(), source, 1);
                    JsonNode list = r.path("list");
                    if (!list.isArray() || list.isEmpty()) continue;
                    for (JsonNode vod : list) {
                        if (v.getTitle().equals(vod.path("vod_name").asText(""))) {
                            pic = XbyService.normalizePic(vod.path("vod_pic").asText(""));
                            if (!pic.isEmpty()) break;
                        }
                    }
                    if (pic.isEmpty()) pic = XbyService.normalizePic(list.get(0).path("vod_pic").asText(""));
                    if (!pic.isEmpty()) break;
                }
                if (pic.isEmpty()) { System.out.println("未找到: " + v.getTitle()); continue; }
                dao.updatePoster(v.getId(), pic);
                updated++;
                System.out.println("已入库: " + v.getTitle() + " -> " + pic.substring(0, Math.min(70, pic.length())));
            } catch (Exception e) {
                System.out.println("失败: " + v.getTitle() + " : " + e.getMessage());
            }
        }
        System.out.println("完成，共补 " + updated + " 张海报");
    }
}
