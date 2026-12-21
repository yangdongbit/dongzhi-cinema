package com.dong.dao;

import com.dong.entity.User;
import com.dong.util.CompatBeanProcessor;
import com.dong.util.DbUtil;
import org.apache.commons.dbutils.BasicRowProcessor;
import org.apache.commons.dbutils.QueryRunner;
import org.apache.commons.dbutils.handlers.BeanHandler;
import org.apache.commons.dbutils.handlers.ScalarHandler;

import java.math.BigInteger;
import java.sql.SQLException;

/**
 * DAO 层：user 表 CRUD，用 DBUtils 的 QueryRunner + Druid 连接池
 * QQ 扫码登录不需要密码，身份凭证是 openid（唯一索引）
 */
public class UserDao {
    private final QueryRunner runner = new QueryRunner(DbUtil.getDataSource());

    /** 用兼容 MySQL 8 驱动的 BeanProcessor 装配实体（LocalDateTime -> Date） */
    private static final BeanHandler<User> USER_HANDLER =
            new BeanHandler<>(User.class, new BasicRowProcessor(new CompatBeanProcessor()));

    /** SELECT 列别名与实体属性一一对应（BeanHandler 按 setter 装配） */
    private static final String COLS =
            "id, openid, nickname, avatar, gender, qq_number AS qqNumber, status, " +
            "last_login_at AS lastLoginAt, created_at AS createdAt, updated_at AS updatedAt ";

    /** 按 openid 查用户（登录时判断是老用户还是新用户） */
    public User findByOpenid(String openid) throws SQLException {
        return runner.query("SELECT " + COLS + "FROM user WHERE openid = ?",
                USER_HANDLER, openid);
    }

    /** 按 id 查用户 */
    public User findById(long id) throws SQLException {
        return runner.query("SELECT " + COLS + "FROM user WHERE id = ?",
                USER_HANDLER, id);
    }

    /** 新用户注册：插入后返回自增 id */
    public long insert(User u) throws SQLException {
        String sql = "INSERT INTO user (openid, nickname, avatar, gender, qq_number, last_login_at) " +
                     "VALUES (?, ?, ?, ?, ?, NOW())";
        BigInteger id = runner.insert(sql, new ScalarHandler<>(),
                u.getOpenid(), u.getNickname(), u.getAvatar(), u.getGender(), u.getQqNumber());
        return id.longValue();
    }

    /** 老用户登录：刷新昵称/头像和最后登录时间 */
    public void touchLogin(User u) throws SQLException {
        runner.update("UPDATE user SET nickname = ?, avatar = ?, gender = ?, last_login_at = NOW() WHERE id = ?",
                u.getNickname(), u.getAvatar(), u.getGender(), u.getId());
    }
}
