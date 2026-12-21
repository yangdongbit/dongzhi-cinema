package com.dong.listener;

import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 监听器 2：在线人数统计（考核要求）
 * Session 创建 +1，销毁（超时/退出登录）-1
 */
public class OnlineCountListener implements HttpSessionListener {
    private static final AtomicInteger ONLINE = new AtomicInteger(0);

    @Override
    public void sessionCreated(HttpSessionEvent se) {
        int count = ONLINE.incrementAndGet();
        System.out.println("[OnlineCountListener] Session 创建，当前在线：" + count);
    }

    @Override
    public void sessionDestroyed(HttpSessionEvent se) {
        int count = ONLINE.decrementAndGet();
        System.out.println("[OnlineCountListener] Session 销毁，当前在线：" + count);
    }

    public static int getOnlineCount() {
        return ONLINE.get();
    }
}
