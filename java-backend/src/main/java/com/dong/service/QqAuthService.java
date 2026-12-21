package com.dong.service;

import com.dong.config.QqConfig;
import com.dong.entity.User;
import com.dong.util.JsonUtil;
import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;

/**
 * Service 层：对接第三方「心月互联」QQ 扫码服务
 * 职责：拿一次性授权码 code 换 QQ 用户信息（openid/昵称/头像）
 */
public class QqAuthService {

    /**
     * code 换用户信息。成功返回带 openid/昵称/头像的 User（未入库），
     * 拿不到 openid（code 无效/已用过/平台异常）返回 null。
     *
     * 平台返回示例：{ "open_id":"...", "nickname":"...", "figureurl_qq":"...", "sex":"男", "qq":"..." }
     * 注意字段名是 open_id（不是官方的 openid），头像有多个候选字段。
     */
    public User fetchQqUser(String code) throws IOException {
        JsonNode node = JsonUtil.getJson(QqConfig.buildUserInfoUrl(code));
        String openid = JsonUtil.firstText(node, "open_id", "openid");
        if (openid.isBlank()) {
            System.err.println("[QqAuthService] code 换信息失败，平台返回：" + node);
            return null;
        }
        User u = new User();
        u.setOpenid(openid);
        u.setNickname(JsonUtil.firstText(node, "nickname", "nick"));
        u.setAvatar(JsonUtil.firstText(node, "figureurl_qq", "figureurl_qq_2", "figureurl_2"));
        u.setGender(JsonUtil.firstText(node, "sex", "gender"));
        u.setQqNumber(JsonUtil.firstText(node, "qq", "qq_number"));
        return u;
    }
}
