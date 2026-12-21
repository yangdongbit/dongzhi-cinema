package com.dong.service;

import com.dong.dao.UserDao;
import com.dong.entity.User;

import java.sql.SQLException;

/**
 * Service 层：用户业务逻辑（QQ 扫码登录），不碰 request/response
 */
public class UserService {
    private final UserDao userDao = new UserDao();

    /**
     * QQ 扫码登录（无密码，身份由 QQ 背书）：
     *  - openid 已存在 → 老用户，刷新昵称/头像和最后登录时间
     *  - openid 不存在 → 自动注册新用户
     *  - status=0（禁用）→ 返回 null，拒绝登录
     */
    public User loginByQq(String openid, String nickname, String avatar,
                          String gender, String qqNumber) throws SQLException {
        if (nickname == null || nickname.isBlank()) {
            nickname = "QQ用户_" + openid.substring(0, Math.min(8, openid.length()));
        }
        User user = userDao.findByOpenid(openid);
        if (user == null) {
            // ===== 首次扫码：自动注册 =====
            User u = new User();
            u.setOpenid(openid);
            u.setNickname(nickname);
            u.setAvatar(avatar == null ? "" : avatar);
            u.setGender(gender == null || gender.isBlank() ? "未知" : gender);
            u.setQqNumber(qqNumber == null ? "" : qqNumber);
            long id = userDao.insert(u);
            return userDao.findById(id);
        }
        // ===== 禁用用户拒绝登录 =====
        if (user.getStatus() != null && user.getStatus() == 0) {
            return null;
        }
        // ===== 老用户：刷新资料和登录时间 =====
        user.setNickname(nickname);
        if (avatar != null && !avatar.isBlank()) user.setAvatar(avatar);
        if (gender != null && !gender.isBlank()) user.setGender(gender);
        userDao.touchLogin(user);
        return user;
    }

    /** 按 id 查用户（刷新 Session 里的资料用） */
    public User getById(long id) throws SQLException {
        return userDao.findById(id);
    }
}
