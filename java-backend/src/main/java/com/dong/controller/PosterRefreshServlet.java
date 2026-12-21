package com.dong.controller;

import com.dong.common.Result;
import com.dong.dao.HotVideoDao;
import com.dong.entity.HotVideo;
import com.dong.service.XbyService;
import com.dong.util.JsonUtil;

import jakarta.servlet.annotation.WebServlet;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 海报补齐 GET /api/hot/poster/refresh
 *
 * 遍历 hot_video 表里 poster 为空的影片：
 *   拿片名调小北云搜索（优先精确匹配片名，否则取第一条）-> vod_pic 补全 -> 写回表。
 * 每部片要走一次搜索授权握手（约 5~10 秒），12 部片约 1~2 分钟，请耐心等待。
 * 已有海报的默认跳过，force=1 时全部重刷。
 */
@WebServlet("/api/hot/poster/refresh")
public class PosterRefreshServlet extends HttpServlet {

    private static final HotVideoDao DAO = new HotVideoDao();

    @Override
    protected void doGet(HttpServletRequest req, HttpServletResponse resp) throws IOException {
        boolean force = "1".equals(req.getParameter("force"));
        try {
            List<HotVideo> all = DAO.listTop(null, 50);
            int updated = 0;
            List<String> missed = new ArrayList<>();
            List<String> done = new ArrayList<>();

            for (HotVideo v : all) {
                if (!force && v.getPoster() != null && !v.getPoster().isBlank()) continue;
                try {
                    String pic = XbyService.findPoster(v.getTitle());
                    if (pic.isEmpty()) {
                        missed.add(v.getTitle());
                        continue;
                    }
                    DAO.updatePoster(v.getId(), pic);
                    updated++;
                    done.add(v.getTitle());
                } catch (Exception e) {
                    System.err.println("[PosterRefresh] " + v.getTitle() + " 失败：" + e.getMessage());
                    missed.add(v.getTitle());
                }
            }

            Map<String, Object> data = new HashMap<>();
            data.put("updated", updated);
            data.put("done", done);
            data.put("missed", missed);
            JsonUtil.writeJson(resp, Result.ok(data));
        } catch (Exception e) {
            e.printStackTrace();
            JsonUtil.writeJson(resp, Result.fail("海报刷新失败：" + e.getMessage()));
        }
    }

}
