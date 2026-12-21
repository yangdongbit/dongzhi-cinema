/*
 Navicat Premium Dump SQL

 Source Server         : mysql
 Source Server Type    : MySQL
 Source Server Version : 80411 (8.4.11)
 Source Host           : localhost:3306
 Source Schema         : video

 Target Server Type    : MySQL
 Target Server Version : 80411 (8.4.11)
 File Encoding         : 65001

 Date: 17/12/2026 22:22:51
*/

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- ----------------------------
-- Table structure for hot_video
-- ----------------------------
DROP TABLE IF EXISTS `hot_video`;
CREATE TABLE `hot_video`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `title` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '片名',
  `category` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '电影' COMMENT '分类：电影/电视剧/动漫/综艺/纪录片',
  `year` int NULL DEFAULT NULL COMMENT '年份',
  `rating` decimal(3, 1) NULL DEFAULT NULL COMMENT '评分（0.0~10.0）',
  `reason` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '推荐理由（AI生成）',
  `poster` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '海报URL（暂时可空，后面接海报接口用）',
  `sort` int NOT NULL DEFAULT 0 COMMENT '排序权重，越小越靠前',
  `status` tinyint NOT NULL DEFAULT 1 COMMENT '状态：1上架 0下架',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间',
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_title_category`(`title` ASC, `category` ASC) USING BTREE,
  INDEX `idx_category_sort`(`category` ASC, `sort` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 76 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '热门影视表' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of hot_video
-- ----------------------------
INSERT INTO `hot_video` VALUES (1, '哪吒之魔童闹海', '电影', 2025, 8.5, '国漫工业天花板，视效与情绪双重燃点', 'https://1img.hitv.com/preview/sp_images/2025/08/14/202508141033316038195.jpg', 0, 1, '2026-12-16 16:25:29', '2026-12-16 16:34:11');
INSERT INTO `hot_video` VALUES (2, '南京照相馆', '电影', 2025, 8.5, '小人物视角切入民族记忆，克制而有力', 'https://0img.hitv.com/preview/sp_images/2025/07/14/202507141137518399008.jpg', 1, 1, '2026-12-16 16:25:29', '2026-12-16 16:34:17');
INSERT INTO `hot_video` VALUES (3, '浪浪山小妖怪', '电影', 2025, 8.5, '打工小妖怪的西游，笑中带泪的成人寓言', 'https://0img.hitv.com/preview/sp_images/2025/04/29/202504291046310342499.jpg', 2, 1, '2026-12-16 16:25:29', '2026-12-16 16:34:21');
INSERT INTO `hot_video` VALUES (4, '生万物', '电视剧', 2025, 7.6, '土地与人的羁绊，群像扎实演技在线', 'http://pic8.iqiyipic.com/image/20250812/02/eb/a_100585021_m_601_m9_260_360.jpg', 3, 1, '2026-12-16 16:25:29', '2026-12-16 16:34:27');
INSERT INTO `hot_video` VALUES (5, '藏海传', '电视剧', 2025, 7.2, '复仇棋局层层反转，服化道考究', 'http://m.ykimg.com/050E0000682EB1F1466814104E116B65', 4, 1, '2026-12-16 16:25:29', '2026-12-16 16:34:33');
INSERT INTO `hot_video` VALUES (6, '捕风追影', '电影', 2025, 7.4, '成龙梁家辉硬桥硬马，港味动作回魂', 'https://2img.hitv.com/preview/sp_images/2025/06/10/202506101020390192565.jpg', 5, 1, '2026-12-16 16:25:29', '2026-12-16 16:34:38');
INSERT INTO `hot_video` VALUES (7, '扫毒风暴', '电视剧', 2025, 7.8, '九十年代缉毒实录，正邪对峙张力足', 'https://vcover-vt-pic.puui.qpic.cn/vcover_vt_pic/0/mzc002008n7xsn31752024791415/0', 6, 1, '2026-12-16 16:25:30', '2026-12-16 16:34:42');
INSERT INTO `hot_video` VALUES (8, 'F1：狂飙飞车', '电影', 2025, 8.2, '实拍赛道声浪炸裂，大银幕专属爽感', 'https://vcover-vt-pic.puui.qpic.cn/vcover_vt_pic/0/mzc00200vlpmg251748231507892/0', 7, 1, '2026-12-16 16:25:30', '2026-12-16 16:34:47');
INSERT INTO `hot_video` VALUES (9, '长安的荔枝', '电视剧', 2025, 7.3, '一颗荔枝照见盛唐官场与打工人困境', 'https://vcover-vt-pic.puui.qpic.cn/vcover_vt_pic/0/mzc00200iyue5he1748255118270/0', 8, 1, '2026-12-16 16:25:30', '2026-12-16 16:34:57');
INSERT INTO `hot_video` VALUES (10, '怪奇物语第五季', '电视剧', 2025, 8.6, '霍金斯终章，情怀与怪物一起收尾', 'https://img.dytt-tupian.com/upload/vod/20251127-1/eb8ca7ee6b002bd82feeb2538fc91417.jpg', 9, 1, '2026-12-16 16:25:30', '2026-12-16 16:35:03');
INSERT INTO `hot_video` VALUES (11, '沙尘暴', '电视剧', 2025, 8.1, '西北荒漠罪案，粗粝质感压迫感强', 'http://m.ykimg.com/050E000066DFA6B6C7BFE912DF16855B', 10, 1, '2026-12-16 16:25:30', '2026-12-16 16:35:08');
INSERT INTO `hot_video` VALUES (12, '碟中谍8：最终清算', '电影', 2025, 7.5, '阿汤哥实拍玩命，系列终局够悲壮', 'http://m.ykimg.com/050E000068D3C7BB1409CB12A3BC13A5', 11, 1, '2026-12-16 16:25:30', '2026-12-16 16:35:12');
INSERT INTO `hot_video` VALUES (64, '狂飙', '电视剧', 2023, 6.0, '省教育整顿驻点指导组下沉京海进行教育整顿工作，决定从京海市政协副主席龚开疆入手。徐忠、纪泽在自查自纠表中发现安欣表格填写详细，游泳馆单独约见他。安欣与按指导组要求讲述了他与高启强相识的经过。 2000 年，大年三十。旧厂街菜市场里，管理员唐小龙、唐小虎兄弟因摊位位置，向鱼贩子高启强索要等离子电视。因送礼不满意，双方因此发生冲突。安欣和李响出警将他们带回局里录口供。安高二人正式相识。2021 年，五十多岁的高启强带着一众老家的乡亲祭拜，在吃盆菜过程中，村民们讨论起凶狠的放贷人刀哥，没想到刀哥正是唐', 'https://pic0.iqiyipic.com/image/20230114/8b/04/a_100476174_m_601_m17_260_360.jpg', 1000, 1, '2026-12-16 17:28:29', '2026-12-16 17:28:29');
INSERT INTO `hot_video` VALUES (65, '流浪地球2', '电影', 2023, 8.3, '　　在并不遥远的未来，太阳急速衰老与膨胀，再过几百年整个太阳系将被它吞噬毁灭。为了应对这场史无前例的危机，地球各国放下芥蒂，成立联合政府，试图寻找人类存续的出路。通过摸索与考量，最终推着地球逃出太阳系', 'https://img.dytt-tupian.com/upload/vod/20250505-1/2c9e3473b50bd28da0d010065a3bfb24.jpg', 1000, 1, '2026-12-16 17:30:33', '2026-12-16 17:30:33');
INSERT INTO `hot_video` VALUES (66, '黑袍纠察队第一季', '电视剧', 2019, 8.6, '　　这是一个超能力者和普通人共存的世界，祖国人（安东尼·斯塔尔 Antony Starr 饰）、火车头（杰西·厄舍 Jessie Usher 饰）、深海主（切斯·克劳福 Chace Crawford', 'https://img.dytt-tupian.com/upload/vod/20250215-1/ad44000880c956cc3521d56d3b6f2889.jpg', 1000, 1, '2026-12-16 17:47:22', '2026-12-16 17:47:22');
INSERT INTO `hot_video` VALUES (67, '复仇者联盟2：奥创纪元', '电影', 2015, 7.5, '　　托尼·斯塔克（小罗伯特·唐尼 Robert Downey Jr. 饰）试图重启一个已经废弃的维和项目，不料该项目却成为危机导火索。世上最强大的超级英雄——钢铁侠、美国队长（克里斯·埃文斯 Chri', 'https://img.dytt-tupian.com/upload/vod/20250617-1/ee014839774f8590cd744fff4cb754f4.jpg', 1000, 1, '2026-12-16 17:51:51', '2026-12-16 17:51:51');
INSERT INTO `hot_video` VALUES (68, '黑袍纠察队第五季', '电视剧', 2026, NULL, '这是祖国人的世界，完全受制于他反复无常、自大狂妄的意志。休伊、母乳和法兰奇被囚禁在一个“自由营”里。星光努力组织抵抗，对抗压倒性的超级英雄力量。喜美子下落不明。但当OI侠布彻再次出现，准备使用一种能将', 'https://img.dytt-tupian.com/upload/vod/20260408-1/c5ebb866f76fa1f3ceeb6d3a2123831d.webp', 1000, 1, '2026-12-16 17:57:40', '2026-12-16 17:57:40');
INSERT INTO `hot_video` VALUES (69, '西行纪 第一季', '动漫', 2018, 7.0, '《西行纪之宿命篇》从正片39集开始，讲述南海一战后，唐三藏等人的西行之旅仍在继续。孙悟空进入阴界转世，敖雪则被龙族宣判处以极刑，绝境之时被古龙所救却遇新危机。与此同时，西行小队重遇牛魔王，与野牛一族共同迎战！西行再续，险象环生，暗魂不归，谁能扭转乾坤？6月2日起《西行纪之宿命篇》每周三早10:00腾讯视频超燃回归！', 'https://puui.qpic.cn/vcover_vt_pic/0/0gsf9fytppje54d1650972661190/0', 1000, 1, '2026-12-16 18:06:22', '2026-12-16 18:06:22');
INSERT INTO `hot_video` VALUES (70, '复仇者联盟5', '电影', 2026, 6.3, '&amp;nbsp;来自三个不同宇宙的深受爱戴的英雄们将被推向一场致命碰撞，面临前所未见的生存威胁。', 'https://img.dytt-tupian.com/upload/vod/20261216-1/ec43a793e76ba477b0ddfe5509f45298.jpg', 1000, 1, '2026-12-16 22:42:11', '2026-12-16 22:42:11');
INSERT INTO `hot_video` VALUES (71, '金刚狼3：殊死一战', '电视剧', 2017, 8.3, '　　故事发生在2029年，彼时，X战警早已经解散，作为为数不多的仅存的变种人，金刚狼罗根（休·杰克曼 Hugh Jackman 饰）和卡利班（斯戴芬·莫昌特 Stephen Merchant 饰）照顾', 'https://img.dytt-tupian.com/upload/vod/20250619-1/56677c042f8cc619ae77b336f725eabe.jpg', 1000, 1, '2026-12-17 00:54:58', '2026-12-17 00:54:58');
INSERT INTO `hot_video` VALUES (72, '熊出没之夏日连连看', '动漫', 2016, 8.8, '　　《熊出没之夏日连连看》延续《熊出没》、《熊出没之环球大冒险》和《熊出没之丛林总动员》、《熊出没之春日对对碰》、《熊出没之冬日乐翻天》轻松搞笑的风格。是《熊出没》系列的第六部。是由深圳华强数字动漫有', 'https://img.dytt-tupian.com/upload/vod/20250730-1/55af417fdadf3da7883f472b23664cb7.jpg', 1000, 1, '2026-12-17 00:57:09', '2026-12-17 00:57:09');
INSERT INTO `hot_video` VALUES (73, '熊出没之夺宝熊兵', '动漫', 2014, 8.2, '　　在一个电闪雷鸣、大雨瓢泼的夜晚，相貌凶恶的大马猴和二狗两个坏家伙驾驶汽车飞驰在森林中间的小路上，后座上放着一只他们极为看重神秘箱子。谁知半路突发意外，他们的车子被撞毁，箱子也飞到了森林中央。与此同', 'https://img.dytt-tupian.com/upload/vod/20250226-1/c55f20e27dd67c0a0ae351508585c76b.jpg', 1000, 1, '2026-12-17 01:15:25', '2026-12-17 01:15:25');
INSERT INTO `hot_video` VALUES (74, '疯狂动物城', '动漫', 2016, 3.0, '　　故事发生在一个所有哺乳类动物和谐共存的美好世界中，兔子朱迪（金妮弗·古德温 Ginnifer Goodwin 配音）从小就梦想着能够成为一名惩恶扬善的刑警，凭借着智慧和努力，朱迪成功的从警校中毕业', 'https://img.dytt-tupian.com/upload/vod/20250318-1/2f3ec1f00256919ec07cc1aed4403e57.jpg', 1000, 1, '2026-12-17 21:13:35', '2026-12-17 21:13:35');
INSERT INTO `hot_video` VALUES (75, '寻梦环游记', '动漫', 2017, 1.0, '　　热爱音乐的米格尔（安东尼·冈萨雷兹 Anthony Gonzalez 配音）不幸地出生在一个视音乐为洪水猛兽的大家庭之中，一家人只盼着米格尔快快长大，好继承家里传承了数代的制鞋产业。一年一度的亡灵', 'https://img.dytt-tupian.com/upload/vod/20250318-1/caf72085f3d41b4b1e0ca43497c061a9.jpg', 1000, 1, '2026-12-17 21:43:33', '2026-12-17 21:43:33');

-- ----------------------------
-- Table structure for user
-- ----------------------------
DROP TABLE IF EXISTS `user`;
CREATE TABLE `user`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `openid` varchar(64) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT 'QQ扫码返回的唯一标识',
  `nickname` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '昵称',
  `avatar` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '头像URL',
  `gender` varchar(10) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '未知' COMMENT '性别',
  `qq_number` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT 'QQ号',
  `status` tinyint NOT NULL DEFAULT 1 COMMENT '状态：1正常 0禁用',
  `last_login_at` datetime NULL DEFAULT NULL COMMENT '最后登录时间',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '注册时间',
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_openid`(`openid` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 3 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '用户表（QQ扫码登录）' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of user
-- ----------------------------
INSERT INTO `user` VALUES (1, 'C1B36A9649314681EC59FCD4EAB16A50', 'Y', 'http://thirdqq.qlogo.cn/ek_qqapp/AQCCLKo9ib5dficK2jWzHa1bgNeIR9hoAuSwprmkIoAv3ZJUXyxNRaY3DJfRRAl9KLHReDYmd6MCSreOGicfmXKzGrKFYytE94MQe6S8LjBuMtHItkpBLA/0', '男', '', 1, '2026-12-17 22:19:06', '2026-12-16 16:00:18', '2026-12-17 22:19:06');

-- ----------------------------
-- Table structure for user_recommend
-- ----------------------------
DROP TABLE IF EXISTS `user_recommend`;
CREATE TABLE `user_recommend`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id` bigint NOT NULL COMMENT '用户ID（关联 user.id）',
  `video_id` bigint NULL DEFAULT NULL COMMENT '影片ID（关联 hot_video.id；库里还没有时为 NULL，入库后回填）',
  `title` varchar(100) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '片名（冗余存储，影片可能尚未入库）',
  `category` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '电影' COMMENT '分类：电影/电视剧/动漫/综艺/纪录片',
  `year` int NULL DEFAULT NULL COMMENT '年份',
  `rating` decimal(3, 1) NULL DEFAULT NULL COMMENT '评分（0.0~10.0，AI给出）',
  `poster` varchar(500) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '海报URL（可空，后面接海报接口补）',
  `reason` varchar(255) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '个性化推荐理由（AI结合该用户观看历史生成）',
  `batch_no` varchar(20) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL DEFAULT '' COMMENT '推荐批次号（如20261216183000，取用户最新批次展示）',
  `sort` int NOT NULL DEFAULT 0 COMMENT '批内排序，越小越靠前（AI推荐优先级）',
  `is_deleted` tinyint NOT NULL DEFAULT 0 COMMENT '软删除：0正常 1不感兴趣',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '推荐生成时间',
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_user_title_category`(`user_id` ASC, `title` ASC, `category` ASC) USING BTREE,
  INDEX `idx_user_batch`(`user_id` ASC, `batch_no` ASC, `is_deleted` ASC, `sort` ASC) USING BTREE,
  INDEX `idx_video`(`video_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 126 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '用户个性化推荐表（Agent根据观看历史生成）' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of user_recommend
-- ----------------------------
INSERT INTO `user_recommend` VALUES (114, 1, NULL, '心灵奇旅', '电影', 2020, 8.7, 'https://pic1.iqiyipic.com/image/20211223/a7/70/v_155122208_m_601_m5_260_360.jpg', '和《寻梦环游记》同一套灵魂世界观，追梦与温情并存，你会喜欢', '20261217222035', 4, 1, '2026-12-17 22:06:14', '2026-12-17 22:21:17');
INSERT INTO `user_recommend` VALUES (115, 1, NULL, '飞屋环游记', '电影', 2009, 9.1, 'https://pic1.iqiyipic.com/image/20210916/92/7d/v_50343421_m_601_m19_260_360.jpg', '你给《疯狂动物城》好评，这部同样笑中带泪，前十分钟催泪神作', '20261217222035', 5, 0, '2026-12-17 22:06:14', '2026-12-17 22:21:00');
INSERT INTO `user_recommend` VALUES (120, 1, NULL, '坏蛋联盟', '电影', 2022, 7.6, 'https://2img.hitv.com/preview/sp_images/2021/12/15/202112151041365983518.jpg', '和《疯狂动物城》一样的拟人动物群像+反转喜剧，节奏爽快', '20261217222035', 0, 0, '2026-12-17 22:21:00', '2026-12-17 22:21:00');
INSERT INTO `user_recommend` VALUES (121, 1, NULL, '欢乐好声音', '电影', 2016, 8.1, 'https://pic4.iqiyipic.com/image/20210916/b4/90/v_112044166_m_601_m10_260_360.jpg', '动物唱歌追梦，兼具动物城的萌和寻梦环游记的音乐感动', '20261217222035', 1, 0, '2026-12-17 22:21:00', '2026-12-17 22:21:00');
INSERT INTO `user_recommend` VALUES (122, 1, NULL, '超能陆战队', '电影', 2014, 8.7, 'https://i0.hdslb.com/bfs/bangumi/image/0823795b5a793fcddef8680afec0421a0486bb1f.png', '像寻梦环游记一样用奇幻包裹亲情治愈，大白比熊大更暖', '20261217222035', 2, 0, '2026-12-17 22:21:00', '2026-12-17 22:21:00');
INSERT INTO `user_recommend` VALUES (123, 1, NULL, '爱宠大机密', '电影', 2016, 7.5, 'https://pic3.iqiyipic.com/image/20210916/66/f2/v_111077311_m_601_m10_260_360.jpg', '城市动物秘密生活，笑点密集，正是你偏爱的合家欢动画', '20261217222035', 3, 0, '2026-12-17 22:21:00', '2026-12-17 22:21:00');

-- ----------------------------
-- Table structure for video_comment
-- ----------------------------
DROP TABLE IF EXISTS `video_comment`;
CREATE TABLE `video_comment`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id` bigint NOT NULL COMMENT '用户ID（关联 user.id）',
  `video_id` bigint NOT NULL COMMENT '影片ID（关联 hot_video.id）',
  `content` varchar(1000) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL COMMENT '评论内容',
  `images` json NULL COMMENT '评论配图URL数组，JSON格式，如 [\"1.jpg\",\"2.jpg\"]，空数组或NULL表示无图',
  `score` decimal(3, 1) NULL DEFAULT NULL COMMENT '评分（0.0~10.0，可空，允许只评论不评分）',
  `parent_id` bigint NOT NULL DEFAULT 0 COMMENT '父评论ID（0表示一级评论，非0表示回复某条评论）',
  `reply_user_id` bigint NULL DEFAULT NULL COMMENT '被回复用户ID（回复时记录，便于展示“回复@某人”）',
  `like_count` int NOT NULL DEFAULT 0 COMMENT '点赞数',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '评论时间',
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`) USING BTREE,
  INDEX `idx_video_time`(`video_id` ASC, `created_at` ASC) USING BTREE,
  INDEX `idx_user_created`(`user_id` ASC, `created_at` ASC) USING BTREE,
  INDEX `idx_parent`(`parent_id` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 9 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '电影评论表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of video_comment
-- ----------------------------
INSERT INTO `video_comment` VALUES (4, 1, 9, '哈哈一般啊', '[\"/upload/comment/77c0930e13314317b181b0d2b16853cb.png\"]', 2.0, 0, NULL, 1, '2026-12-17 20:58:29', '2026-12-17 20:59:09');
INSERT INTO `video_comment` VALUES (7, 1, 74, '好看啊', NULL, NULL, 0, NULL, 0, '2026-12-17 21:13:48', '2026-12-17 21:13:48');

-- ----------------------------
-- Table structure for video_comment_like
-- ----------------------------
DROP TABLE IF EXISTS `video_comment_like`;
CREATE TABLE `video_comment_like`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `comment_id` bigint NOT NULL COMMENT '评论ID（关联 video_comment.id）',
  `user_id` bigint NOT NULL COMMENT '用户ID（关联 user.id）',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '点赞时间',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_comment_user`(`comment_id` ASC, `user_id` ASC) USING BTREE,
  INDEX `idx_user_created`(`user_id` ASC, `created_at` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 4 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '评论点赞表' ROW_FORMAT = DYNAMIC;

-- ----------------------------
-- Records of video_comment_like
-- ----------------------------
INSERT INTO `video_comment_like` VALUES (3, 4, 1, '2026-12-17 20:59:09');

-- ----------------------------
-- Table structure for watch_history
-- ----------------------------
DROP TABLE IF EXISTS `watch_history`;
CREATE TABLE `watch_history`  (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '主键',
  `user_id` bigint NOT NULL COMMENT '用户ID（关联 user.id）',
  `video_id` bigint NOT NULL COMMENT '影片ID（关联 hot_video.id，播放成功已入库）',
  `line_name` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '播放线路名（如：腾讯/备用线路1）',
  `episode` varchar(50) CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NULL DEFAULT '' COMMENT '观看的集数（电影为空）',
  `watch_count` int NOT NULL DEFAULT 1 COMMENT '观看次数（每播一次+1）',
  `is_deleted` tinyint NOT NULL DEFAULT 0 COMMENT '软删除：0正常 1已删除',
  `last_watched_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '最近观看时间',
  `created_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '首次观看时间',
  `updated_at` datetime NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (`id`) USING BTREE,
  UNIQUE INDEX `uk_user_video`(`user_id` ASC, `video_id` ASC) USING BTREE,
  INDEX `idx_user_deleted_time`(`user_id` ASC, `is_deleted` ASC, `last_watched_at` ASC) USING BTREE
) ENGINE = InnoDB AUTO_INCREMENT = 24 CHARACTER SET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '用户观看历史表' ROW_FORMAT = Dynamic;

-- ----------------------------
-- Records of watch_history
-- ----------------------------
INSERT INTO `watch_history` VALUES (13, 1, 72, '线路2', '第1集', 1, 0, '2026-12-17 00:57:09', '2026-12-17 00:57:09', '2026-12-17 00:57:09');
INSERT INTO `watch_history` VALUES (14, 1, 73, '线路2', '', 4, 0, '2026-12-17 22:20:08', '2026-12-17 01:15:25', '2026-12-17 22:20:08');
INSERT INTO `watch_history` VALUES (15, 1, 9, '线路2', '第01集', 2, 0, '2026-12-17 20:59:08', '2026-12-17 20:57:18', '2026-12-17 20:59:08');
INSERT INTO `watch_history` VALUES (17, 1, 74, '线路2', 'HD国语', 2, 0, '2026-12-17 22:06:59', '2026-12-17 21:13:35', '2026-12-17 22:06:59');
INSERT INTO `watch_history` VALUES (18, 1, 75, '线路2', '', 1, 0, '2026-12-17 21:43:33', '2026-12-17 21:43:33', '2026-12-17 21:43:33');
INSERT INTO `watch_history` VALUES (23, 1, 70, '线路2', '', 1, 0, '2026-12-17 22:21:53', '2026-12-17 22:21:53', '2026-12-17 22:21:53');

SET FOREIGN_KEY_CHECKS = 1;
