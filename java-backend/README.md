# java —— 冬至放映厅后端（QQ 扫码登录）

Servlet + MVC 分层 + 过滤器 + 监听器 + Cookie/Session，前后端分离（前端在 `../vue`）。

## 技术栈

| 项 | 说明 |
|---|---|
| JDK | 21（本机 `C:\Program Files\Java\jdk-21.0.12`） |
| Servlet | 6.0（jakarta.servlet，**需要 Tomcat 10.1+**，本机 IDEA 用的是 10.1.61） |
| 数据库 | MySQL（video 库 user 表）+ Druid 连接池 + commons-dbutils |
| JSON | Jackson；外部 HTTP 用 JDK HttpClient |
| AI | LangChain4j 1.0.1（OpenAI 兼容模块，接阿里云千问 qwen4-max） |
| 构建 | Maven（本机 `D:\YingYong\apache-maven-3.10.0`） |

## 目录结构（MVC 分层）

```
java/
├─ pom.xml                      Maven 配置（war 打包）
├─ maven-settings.xml           阿里云镜像（加速依赖下载）
├─ sql/init.sql                 建库建表脚本（与根目录 video.sql 一致）
└─ src/main/
   ├─ java/com/dong/
   │  ├─ controller/            C：Servlet（QqLogin/QqCallback/UserInfo/Logout/Ping/Hello/AgentHot/AgentChat）
   │  ├─ service/               业务逻辑层（UserService、QqAuthService、AgentService、HotVideoService）
   │  ├─ dao/                   数据访问层（UserDao、HotVideoDao，DBUtils）
   │  ├─ entity/                M：实体类（User → user 表、HotVideo → hot_video 表）
   │  ├─ config/                QqConfig（QQ 登录配置）、AiConfig（大模型配置）
   │  ├─ filter/                过滤器×3：编码 / 跨域 / 登录校验
   │  ├─ listener/              监听器×2：应用启动初始化 / 在线人数统计
   │  ├─ util/                  DbUtil（Druid）、JsonUtil
   │  └─ common/                Result 统一返回格式
   ├─ resources/
   │  ├─ druid.properties       数据库连接配置（video 库）
   │  ├─ qq.properties          QQ 扫码登录配置（token / 前端回跳地址）
   │  └─ ai.properties          大模型配置（千问接口地址 / apiKey / 模型名）
   └─ webapp/
      ├─ WEB-INF/web.xml        过滤器/监听器注册、Session 超时
      └─ index.html             首页
```

> V（视图）由 Vue 前端承担，后端只返回 JSON —— 这就是前后端分离下的 MVC。

## 接口一览

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/ping` | 健康检查（返回在线人数） |
| GET | `/api/hello` | 测试接口，返回「杨冬你好」，支持 `?name=xxx` |
| GET | `/api/qq/login` | 获取心月互联扫码页地址，返回 `data.loginUrl` |
| GET | `/qq/callback?code=` | 扫码回调：code 换 QQ 信息 → openid 查找/注册 → Session+Cookie → 302 回前端 |
| GET | `/api/user/info` | 当前登录用户（LoginFilter 保护，未登录返回 401） |
| GET | `/api/logout` | 退出登录，销毁 Session、清 Cookie |
| GET | `/api/agent/hot` | AI 热门影视榜单（LangChain4j → 千问），`?type=all/movie/tv&count=12`，结果缓存 10 分钟 |
| GET | `/api/agent/hot/refresh` | **AI 生成榜单并写入 hot_video 表**（去重 upsert），`?type=all/movie/tv&count=12`，耗时约 20~60 秒 |
| GET | `/api/hot/list` | 读库版热门榜单（毫秒级），`?category=电影/电视剧&limit=12`，表空时自动触发一次 AI 生成 |
| POST | `/api/agent/chat` | AI 影视助手对话（扩展入口），body：`{"message":"推荐几部悬疑片"}` |
| GET | `/api/video/search` | 小北云视频搜索，`?wd=片名&source=main\|backup&page=1`，首次约 5~15 秒（授权握手），缓存 60 秒 |
| GET | `/api/video/play` | 生成播放地址，`?url=剧集地址&platform=线路key&source=main`，返回 `{url, kind}` |
| GET | `/player` | 播放页：m3u8 用内置 hls.js 直接播；解析播放器代理到本地域，失败 302 兜底 |
| GET | `/api/hot/poster/refresh` | 给 hot_video 表补海报（按片名搜小北云取 vod_pic），`?force=1` 全量重刷，12 部约 2 分钟 |

## AI Agent（LangChain4j）

- 依赖 `langchain4j` + `langchain4j-open-ai`，用 OpenAI 兼容协议直连千问：
  `https://maas.qianwenaiapi.com/compatible-mode/v1`，模型 `qwen4-max`
- **`ai.properties` 里的 `ai.apiKey` 需要自己填**，填好后重新打包/重启 Tomcat 生效；
  未配置时接口返回友好提示（code=500，msg 说明去填 key），不会抛堆栈
- `AgentService.chat(system, user)` 是通用入口，后续新功能（推荐、剧情问答、文案生成）都从这里扩展
- 热门榜单让模型输出结构化 JSON（title/type/year/genre/score/reason），
  `extractJsonArray` 容错剥离 markdown 围栏，同参数 10 分钟缓存避免重复烧 token

### 热门榜单落库（hot_video 表）

```
/api/agent/hot/refresh → AgentService 生成 JSON 榜单
   → HotVideoService 解析清洗（片名/年份/评分校验，movie/tv → 电影/电视剧）
   → HotVideoDao.upsert：INSERT ... ON DUPLICATE KEY UPDATE
     （唯一索引 uk_title_category 去重，重复刷新只更新评分/理由/排序）
/api/hot/list → 直接查库返回（首页用这个，快且不烧 token）
```

- 表为空时 `/api/hot/list` 会自动触发一次 AI 生成（冷启动），之后都走数据库
- 建表 SQL 在根目录 `video.sql`（hot_video 表），字段含 sort 排序权重、status 上下架开关

## 小北云视频接口（Java 复刻，纯 JDK 零新依赖）

复刻自 `D:\张家界学院\冬冬视频\获取视频列表.py`，核心在 `util/XbyCrypto.java` + `service/XbyService.java`：

- **报文加解密**：38 字节会话种子 → 多轮 HMAC-SHA256 派生 aes/mac/inner/outer 四把会话密钥
  → 内层 XOR 密钥流 + AES-256-CBC → 外层 HMAC 校验 + XOR/分块反转/半字节交换/循环移位混淆
  → 小写字母表 Base32。响应恒时比较 HMAC 防篡改
- **搜索授权四步握手**：`search_batch_open` → `search_batch_part`×3（RSA-OAEP-SHA256 工作量证明）
  → `search_batch_poll` 轮询（1.1s 间隔）拿 `search_grant` → `search`。grant 按关键词缓存 5 分钟
- **播放令牌**：qq/qiyi 等大平台剧集地址加密成 `v2.` 令牌走 tyjxbox 解析播放器；
  jsm3u8/jsyun 直连 m3u8；备用源 dytt 系拼专用解析
- **已验证**：与 Python 原版双向交叉解密一致；真实搜索/授权/播放令牌全部跑通；
  hot_video 表 12 部影片海报已全部入库（芒果TV/爱奇艺/优酷/腾讯官方封面图）

## QQ 扫码登录流程

```
Vue 登录页 ── GET /api/qq/login ──> 拿到 loginUrl，整页跳转
   → 心月互联扫码页（手机 QQ 扫码确认）
   → 302 回调 GET /qq/callback?code=xxx（本后端）
       ① QqAuthService：code 换用户信息（open_id/昵称/头像）
       ② UserService.loginByQq：按 openid 查 user 表，没有则自动注册
       ③ Session 存 loginUser（LoginFilter 靠它放行）+ Cookie 记昵称 7 天
   → 302 回 http://localhost:5173/login?qq=ok
Vue 检测 qq=ok → 调 /api/user/info 刷新登录态 → 进首页
```

### ⚠️ 跑通前必须做的两件事

1. **申请 token**：到 `qq.wch666.com` 登记回调地址
   `http://localhost:8080/java_backend_war/qq/callback`（与你 Tomcat 实际访问地址一字不差），
   把拿到的 token 填进 `src/main/resources/qq.properties` 的 `qq.token`
2. **配置数据库**：MySQL 执行根目录 `video.sql`（或 `sql/init.sql`），
   把 `druid.properties` 的 `password` 改成你本机 MySQL 密码

## 构建

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-21.0.12'
cd java
& 'D:\YingYong\apache-maven-3.10.0\bin\mvn.cmd' -s maven-settings.xml package
# 产物：target\java.war
```

## 运行（需要 Tomcat 10.1+）

本机 IDEA 已配置 Tomcat 10.1.61。两种方式任选：

1. **IDEA**：Deployment 里工件的 Application context 当前为 `/java_backend_war`（前端 vite 代理与之对应，改这里要同步改 `vue/vite.config.ts`），启动后访问 <http://localhost:8080/java_backend_war/api/hello>
2. **手动部署**：把 `target\java.war` 丢进 Tomcat 的 `webapps\`，运行 `bin\startup.bat`，访问 <http://localhost:8080/java/api/hello>

> 注意：代码用的是 jakarta.servlet 包，**不能部署到 Tomcat 9**（那是 javax 时代）。

## 考核要求对照

- ✅ Servlet（6 个 Controller）
- ✅ MVC 分层（controller / service / dao / entity，V 由 Vue 承担）
- ✅ 监听器（AppInitListener + OnlineCountListener）
- ✅ 过滤器（EncodingFilter + CorsFilter + LoginFilter）
- ✅ Cookie（记住昵称 7 天）+ Session（登录状态，30 分钟超时）
- ✅ MySQL + Druid + DBUtils（UserDao 全部走 QueryRunner）
