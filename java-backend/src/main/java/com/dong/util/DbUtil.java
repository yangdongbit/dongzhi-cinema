package com.dong.util;

import com.alibaba.druid.pool.DruidDataSourceFactory;

import javax.sql.DataSource;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Properties;

/**
 * 数据库工具类：Druid 连接池 + DBUtils（考核要求）
 * DAO 层配合 commons-dbutils 的 QueryRunner 使用：
 *   new QueryRunner(DbUtil.getDataSource()).query(sql, new BeanListHandler<>(User.class), args);
 */
public class DbUtil {
    private static DataSource dataSource;

    /** 由 AppInitListener 在应用启动时调用 */
    public static void init() {
        try (InputStream in = DbUtil.class.getClassLoader().getResourceAsStream("druid.properties")) {
            Properties props = new Properties();
            props.load(in);
            dataSource = DruidDataSourceFactory.createDataSource(props);
            System.out.println("[DbUtil] Druid 连接池初始化完成");
        } catch (Exception e) {
            // 空壳阶段允许数据库没配好也能启动，用到 DAO 时才会报错
            System.err.println("[DbUtil] 连接池初始化失败（请检查 druid.properties 和 MySQL）：" + e.getMessage());
        }
    }

    public static DataSource getDataSource() {
        return dataSource;
    }

    public static Connection getConnection() throws SQLException {
        if (dataSource == null) {
            throw new SQLException("数据源未初始化，请先配置 druid.properties 并启动 MySQL");
        }
        return dataSource.getConnection();
    }
}
