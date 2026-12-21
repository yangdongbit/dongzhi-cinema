package com.dong.util;

import redis.clients.jedis.Jedis;
import redis.clients.jedis.JedisPool;
import redis.clients.jedis.JedisPoolConfig;

import java.io.InputStream;
import java.util.Properties;
import java.util.function.Function;

/**
 * Redis 工具类：Jedis 连接池（redis.properties 配置 host/port）。
 * 用途：个性化推荐的旧批次归档缓存、每用户上次生成时间戳、「不感兴趣」黑名单。
 *
 * 容错设计：Redis 没启动 / 连不上时所有方法返回 null / false，
 * 上层自动降级走 MySQL 兜底，不影响推荐主流程。
 */
public class RedisUtil {
    private static JedisPool pool;
    private static volatile boolean warned;   // 连不上只提醒一次，避免刷屏

    /** 由 AppInitListener 在应用启动时调用 */
    public static void init() {
        try (InputStream in = RedisUtil.class.getClassLoader().getResourceAsStream("redis.properties")) {
            Properties props = new Properties();
            if (in != null) props.load(in);
            JedisPoolConfig cfg = new JedisPoolConfig();
            cfg.setMaxTotal(8);
            cfg.setMaxIdle(4);
            cfg.setTestOnBorrow(true);
            String host = props.getProperty("redis.host", "127.0.0.1");
            int port = Integer.parseInt(props.getProperty("redis.port", "6379"));
            int timeout = Integer.parseInt(props.getProperty("redis.timeout", "2000"));
            pool = new JedisPool(cfg, host, port, timeout);
            try (Jedis j = pool.getResource()) {
                System.out.println("[RedisUtil] Redis 连接成功 " + host + ":" + port + " -> " + j.ping());
            }
        } catch (Exception e) {
            System.err.println("[RedisUtil] Redis 初始化失败（推荐将降级走 MySQL）：" + e.getMessage());
        }
    }

    public static void close() {
        if (pool != null) pool.close();
        pool = null;
    }

    /** Redis 当前是否可用（PING 一次） */
    public static boolean available() {
        return exec(j -> "PONG".equalsIgnoreCase(j.ping()), false);
    }

    /** 执行一段 Redis 操作；池未初始化或连接异常时返回 fallback */
    public static <T> T exec(Function<Jedis, T> fn, T fallback) {
        if (pool == null) return fallback;
        try (Jedis j = pool.getResource()) {
            return fn.apply(j);
        } catch (Exception e) {
            if (!warned) {
                warned = true;
                System.err.println("[RedisUtil] Redis 操作失败，降级走 MySQL：" + e.getMessage());
            }
            return fallback;
        }
    }

    /** SET key value EX seconds（带过期时间的字符串缓存） */
    public static boolean setex(String key, int seconds, String value) {
        return exec(j -> "OK".equalsIgnoreCase(j.setex(key, seconds, value)), false);
    }

    public static String get(String key) {
        return exec(j -> j.get(key), null);
    }

    public static boolean set(String key, String value) {
        return exec(j -> "OK".equalsIgnoreCase(j.set(key, value)), false);
    }

    public static boolean del(String key) {
        return exec(j -> j.del(key) > 0, false);
    }

    /** 集合添加成员（不感兴趣黑名单，永久保留） */
    public static boolean sadd(String key, String member) {
        return exec(j -> j.sadd(key, member) >= 0, false);
    }

    public static java.util.Set<String> smembers(String key) {
        return exec(j -> j.smembers(key), null);
    }
}
