package com.dong.controller;

import com.dong.common.Result;
import com.dong.dao.HotVideoDao;
import com.dong.entity.HotVideo;
import com.dong.service.XbyService;
import com.dong.util.JsonUtil;
import com.dong.util.RedisUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 视频搜索 GET /api/video/search?wd=片名[&source=main|backup][&page=1]
 *
 * 默认：主源 + 备用源一次全返回（合并 list，每条带 source 字段区分）。
 * 带 source=main / source=backup 时只查对应单源（兼容旧调用）。
 *
 * 走小北云加密接口（自动完成搜索授权四步握手）。
 * 首次搜一个新关键词约需 5~10 秒（握手轮询）；之后命中 Redis 缓存
 * （结果 12 小时 / grant 30 分钟，重启 Tomcat 不丢）秒回。
 * 返回：{ keyword, total, mainCount, backupCount, list:[{source, name, cover, platforms...}] }
 */
@WebServlet("/api/video/search")
public class VideoSearchServlet extends HttpServlet {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        String wd = req.getParameter("wd");
        if (wd == null || wd.isBlank() || wd.length() > 80) {
            JsonUtil.writeJson(resp, Result.fail("参数 wd（片名）必填，且不超过 80 字"));
            return;
        }
        String keyword = wd.trim();
        String src = req.getParameter("source"); // null=全源合并；main/backup=单源
        int page = 1;
        try { page = Integer.parseInt(req.getParameter("page")); } catch (NumberFormatException ignored) { }
        page = Math.max(1, Math.min(20, page));

        // 演示/调试开关：?local=1 强制走本地兜底（便于答辩展示降级效果）
        if ("1".equals(req.getParameter("local"))) {
            writeLocalFallback(resp, keyword, new IllegalStateException("本地兜底演示模式 local=1"));
            return;
        }

        ArrayNode list = MAPPER.createArrayNode();
        int mainCount = 0, backupCount = 0, total = 0, pagecount = 1;
        Exception mainError = null;

        // ---- 主源（source=backup 时跳过）----
        if (!"backup".equals(src)) {
            try {
                JsonNode raw = XbyService.search(keyword, "main", page);
                for (JsonNode vod : raw.path("list")) {
                    list.add(XbyService.normalizeVideo(vod, "main"));
                    mainCount++;
                }
                total += raw.path("total").asInt(0);
                pagecount = Math.max(pagecount, raw.path("pagecount").asInt(1));
            } catch (Exception e) {
                mainError = e;
                e.printStackTrace();
            }
        }

        // ---- 备用源（source=main 时跳过；失败不影响主源结果）----
        if (!"main".equals(src)) {
            try {
                JsonNode raw = XbyService.search(keyword, "backup", page);
                for (JsonNode vod : raw.path("list")) {
                    list.add(XbyService.normalizeVideo(vod, "backup"));
                    backupCount++;
                }
                total += raw.path("total").asInt(0);
                pagecount = Math.max(pagecount, raw.path("pagecount").asInt(1));
            } catch (Exception e) {
                // 备用源挂了只打日志，主源照常返回；两边都挂才报错
                e.printStackTrace();
                if (mainError != null && list.isEmpty()) {
                    writeLocalFallback(resp, keyword, mainError);
                    return;
                }
            }
        }
        if (mainError != null && list.isEmpty()) {
            writeLocalFallback(resp, keyword, mainError);
            return;
        }

        // 注意：搜索不入库。只有用户真正播放且库里没有的影片才入库
        // （前端开播时上报 /api/video/save），避免搜一次灌进一堆无关结果。
        Map<String, Object> data = new HashMap<>();
        data.put("keyword", keyword);
        data.put("source", src == null ? "all" : src);
        data.put("total", Math.max(total, list.size()));
        data.put("mainCount", mainCount);
        data.put("backupCount", backupCount);
        data.put("pagecount", pagecount);
        data.put("list", list);
        JsonUtil.writeJson(resp, Result.ok(data));
    }

    /**
     * 上游主+备源都失败时的本地兜底：按片名模糊匹配 hot_video 库返回结果，
     * 保证上游抖动（如 HTTP 522）时搜索页不至于全空。
     * 播放过的片在 Redis 存有线路快照（xby:playinfo:{片名}）可直接播；
     * 没播过的只返回元数据（点击播放会再试上游）。
     * 返回 data.degraded=true 供前端提示"已降级为本地片库"。
     */
    private void writeLocalFallback(HttpServletResponse resp, String keyword, Exception cause) throws IOException {
        ArrayNode local = MAPPER.createArrayNode();
        try {
            List<HotVideo> matches = new HotVideoDao().searchByTitle(keyword, 20);
            for (HotVideo h : matches) {
                ObjectNode n = null;
                String snap = RedisUtil.get("xby:playinfo:" + h.getTitle());
                if (snap != null) {
                    try { n = (ObjectNode) MAPPER.readTree(snap); } catch (Exception ignored) { }
                }
                if (n == null) {
                    n = MAPPER.createObjectNode();
                    n.put("name", h.getTitle());
                    n.put("cover", h.getPoster() == null ? "" : h.getPoster());
                    n.put("year", h.getYear() == null ? "" : String.valueOf(h.getYear()));
                    n.put("score", h.getRating() == null ? "" : h.getRating().toPlainString());
                    n.put("typeName", h.getCategory());
                    n.put("class", h.getCategory());
                    n.put("blurb", h.getReason() == null ? "" : h.getReason());
                    n.put("remarks", "");
                    n.set("platforms", MAPPER.createArrayNode());
                }
                n.put("source", "local");
                local.add(n);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        if (local.isEmpty()) {
            JsonUtil.writeJson(resp, Result.fail("搜索失败：" + cause.getMessage() + "（本地库也无匹配）"));
            return;
        }
        Map<String, Object> data = new HashMap<>();
        data.put("keyword", keyword);
        data.put("source", "local");
        data.put("total", local.size());
        data.put("mainCount", 0);
        data.put("backupCount", 0);
        data.put("pagecount", 1);
        data.put("list", local);
        data.put("degraded", true);
        JsonUtil.writeJson(resp, Result.ok(data));
    }
}
