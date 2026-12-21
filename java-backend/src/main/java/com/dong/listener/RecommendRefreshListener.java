package com.dong.listener;

import com.dong.service.RecommendService;
import com.dong.util.RedisUtil;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 监听器 3：个性化推荐自动刷新定时器（考核要求：监听器的实际应用）
 *
 * 应用启动时开一个后台调度线程，每分钟扫一遍有推荐记录的用户：
 *   距该用户上次生成 ≥30 分钟（Redis recommend:ts:{uid} 时间戳）→ 后台调 Agent 重新生成 6 条，
 *   先补齐封面再落库，旧批次转存 Redis 后从 MySQL 物理删除。
 * 应用卸载时关闭调度线程和 Redis 连接池，避免 Tomcat 热部署时线程泄漏。
 */
public class RecommendRefreshListener implements ServletContextListener {

    private ScheduledExecutorService scheduler;

    @Override
    public void contextInitialized(ServletContextEvent sce) {
        // Redis 先于定时器初始化（生成时间戳/归档缓存都靠它）
        RedisUtil.init();
        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "recommend-refresh-timer");
            t.setDaemon(true);
            return t;
        });
        // 启动 60 秒后开始，每分钟扫一次（30 分钟到期判断在 Service 里按用户时间戳做）
        scheduler.scheduleWithFixedDelay(() -> {
            try {
                int n = RecommendService.refreshDueUsers();
                if (n > 0) System.out.println("[RecommendRefreshListener] 本轮触发自动刷新 " + n + " 个用户");
            } catch (Exception e) {
                System.err.println("[RecommendRefreshListener] 定时刷新异常：" + e.getMessage());
            }
        }, 60, 60, TimeUnit.SECONDS);
        System.out.println("[RecommendRefreshListener] 推荐自动刷新定时器已启动（每 30 分钟/用户）");
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {
        if (scheduler != null) scheduler.shutdownNow();
        RecommendService.shutdown();
        RedisUtil.close();
        System.out.println("[RecommendRefreshListener] 定时器与 Redis 连接池已关闭");
    }
}
