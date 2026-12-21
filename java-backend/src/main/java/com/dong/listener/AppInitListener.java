package com.dong.listener;

import com.dong.util.DbUtil;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;

/**
 * 监听器 1：应用生命周期监听（考核要求）
 * Tomcat 部署本应用时初始化 Druid 连接池，卸载时打印日志
 */
public class AppInitListener implements ServletContextListener {
    @Override
    public void contextInitialized(ServletContextEvent sce) {
        System.out.println("[AppInitListener] 应用启动：" + sce.getServletContext().getContextPath());
        DbUtil.init();
        com.dong.util.UploadUtil.init(); // 评论图片上传目录（存后端磁盘，war 重部署不丢）
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {
        System.out.println("[AppInitListener] 应用关闭，释放资源");
    }
}
