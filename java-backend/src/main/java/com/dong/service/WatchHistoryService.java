package com.dong.service;

import com.dong.dao.WatchHistoryDao;
import com.dong.entity.WatchHistory;

import java.util.List;

/**
 * Service 层：用户观看历史
 * 业务规则：
 *   - 播放成功才记录（由 /api/video/save 入库后联动，登录用户才记）
 *   - 同一用户同一影片只一条记录，重看 +1 次并刷新线路/集数
 *   - 删除是软删除（is_deleted=1），删过又重看会自动复活
 */
public class WatchHistoryService {

    private static final WatchHistoryDao DAO = new WatchHistoryDao();

    /** 记录一次观看（线路名/集数截断防超列宽） */
    public static void record(long userId, long videoId, String lineName, String episode) throws Exception {
        DAO.record(userId, videoId, cut(lineName, 50), cut(episode, 50));
    }

    /** 我的最近观看列表（JOIN 影片信息） */
    public static List<WatchHistory> list(long userId, int limit) throws Exception {
        if (limit <= 0 || limit > 100) limit = 50;
        return DAO.listByUser(userId, limit);
    }

    /** 软删除一条（只能删自己的） */
    public static boolean delete(long userId, long historyId) throws Exception {
        return DAO.softDelete(userId, historyId);
    }

    /** 清空我的历史（全部软删除） */
    public static int clear(long userId) throws Exception {
        return DAO.softDeleteAll(userId);
    }

    private static String cut(String s, int max) {
        if (s == null) return "";
        s = s.trim();
        return s.length() > max ? s.substring(0, max) : s;
    }
}