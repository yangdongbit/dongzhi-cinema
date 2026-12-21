package com.dong.service;

import com.dong.config.AiConfig;

import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AI Agent 服务层（基于 LangChain4j）
 *
 * 设计成通用入口：
 *  - chat(systemPrompt, userMessage)：底层对话能力，后续加功能（推荐、简介生成、问答…）都从这里长出来
 *  - hotVideos()：当前第一个能力——让大模型给出热门电影/电视剧榜单
 *
 * 模型客户端按配置懒加载 + 缓存；改了 ai.properties 重启 Tomcat 即生效。
 */
public class AgentService {

    /** 缓存的模型客户端（key 变化时重建，方便换 key/换模型） */
    private static volatile ChatModel cachedModel;
    private static volatile String cachedKey;

    /** 热门榜单缓存：大模型响应慢，同一参数 10 分钟内直接复用 */
    private static final Map<String, Cached> HOT_CACHE = new ConcurrentHashMap<>();
    private static final long CACHE_TTL_MS = 10 * 60 * 1000L;

    private record Cached(long time, String json) {}

    /** 懒加载构建 LangChain4j 的 OpenAI 兼容客户端（指向千问 compatible-mode） */
    private static ChatModel model() {
        String key = AiConfig.apiKey();
        if (cachedModel == null || !key.equals(cachedKey)) {
            synchronized (AgentService.class) {
                if (cachedModel == null || !key.equals(cachedKey)) {
                    cachedModel = OpenAiChatModel.builder()
                            .baseUrl(AiConfig.baseUrl())
                            .apiKey(key)
                            .modelName(AiConfig.model())
                            .temperature(AiConfig.temperature())
                            .timeout(Duration.ofSeconds(AiConfig.timeoutSeconds()))
                            .build();
                    cachedKey = key;
                }
            }
        }
        return cachedModel;
    }

    /**
     * 通用对话入口：system 定人设/规则，user 是具体任务。
     * 以后加新功能（影片推荐、剧情问答、海报文案…）都调这个方法。
     */
    public static String chat(String systemPrompt, String userMessage) {
        if (!AiConfig.ready()) {
            throw new IllegalStateException("大模型 API Key 还没配置：请在 java/src/main/resources/ai.properties 填写 ai.apiKey 后重启 Tomcat");
        }
        String system = systemPrompt == null ? "" : systemPrompt;
        return model().chat(dev.langchain4j.data.message.SystemMessage.from(system),
                            dev.langchain4j.data.message.UserMessage.from(userMessage))
                      .aiMessage().text();
    }

    /**
     * 带图片的多模态对话（千问 VL）：system 定规则，user 文本 + 若干张图片一起发。
     * 模型名优先取 -Dai.visionModel / ai.properties 的 ai.visionModel，缺省 qwen-vl-max。
     * 调用失败（当前渠道不支持视觉等）直接抛异常，由调用方回退纯文本。
     */
    public static String chatWithImages(String systemPrompt, String userText, java.util.List<dev.langchain4j.data.image.Image> images) {
        if (!AiConfig.ready()) {
            throw new IllegalStateException("大模型 API Key 还没配置");
        }
        String visionModel = AiConfig.visionModel();
        ChatModel vl = OpenAiChatModel.builder()
                .baseUrl(AiConfig.baseUrl())
                .apiKey(AiConfig.apiKey())
                .modelName(visionModel)
                .temperature(AiConfig.temperature())
                .timeout(Duration.ofSeconds(AiConfig.timeoutSeconds()))
                .build();
        java.util.List<dev.langchain4j.data.message.Content> parts = new java.util.ArrayList<>();
        parts.add(dev.langchain4j.data.message.TextContent.from(userText));
        for (dev.langchain4j.data.image.Image img : images) {
            parts.add(dev.langchain4j.data.message.ImageContent.from(img));
        }
        System.out.println("[Agent] 多模态调用 model=" + visionModel + " 图片数=" + images.size());
        return vl.chat(dev.langchain4j.data.message.SystemMessage.from(systemPrompt == null ? "" : systemPrompt),
                       dev.langchain4j.data.message.UserMessage.from(parts))
                 .aiMessage().text();
    }

    /**
     * 热门影视榜单：让大模型输出结构化 JSON（title/type/year/score/reason）。
     * @param type all=全部 / movie=电影 / tv=电视剧
     * @param count 条数（1~20）
     * @return 大模型给出的 JSON 数组文本（Servlet 层再解析校验）
     */
    public static String hotVideos(String type, int count) {
        String cacheKey = type + ":" + count;
        Cached c = HOT_CACHE.get(cacheKey);
        if (c != null && System.currentTimeMillis() - c.time() < CACHE_TTL_MS) {
            return c.json();
        }

        String scope = switch (type) {
            case "movie" -> "热门电影";
            case "tv" -> "热门电视剧";
            default -> "热门电影和电视剧";
        };

        String system = """
                你是「冬至放映厅」影视站的选片编辑，熟悉国内外影视作品。
                只输出 JSON，不要输出任何解释、markdown 代码块标记或多余文字。""";

        String user = ("请列出当下%s共 %d 部，按热度从高到低排序。" +
                "输出 JSON 数组，每个元素字段如下：" +
                "title(片名)、type(movie 或 tv)、year(年份数字)、genre(类型如 科幻/悬疑/古装)、" +
                "score(豆瓣评分数字，没有则给合理估计)、reason(一句话推荐理由，30字内)。" +
                "要求片名真实存在，不要编造。").formatted(scope, count);

        String answer = chat(system, user);
        String json = extractJsonArray(answer);
        HOT_CACHE.put(cacheKey, new Cached(System.currentTimeMillis(), json));
        return json;
    }

    /**
     * 个性化推荐：结合用户观看历史，让大模型推荐影片（可以是库里没有的新片）。
     * 不做缓存 —— 每个用户的历史不同，且"换一批"要出新结果。
     * @param historyDesc 观看历史描述文本（片名+分类+次数，Service 层拼好）
     * @param excludeTitles 不要推荐的片名（已看过的 + 用户点过不感兴趣的）
     * @param count 条数
     * @return JSON 数组文本：[{title,type,year,genre,score,reason}...]
     */
    public static String recommend(String historyDesc, java.util.List<String> excludeTitles, int count) {
        return recommend(historyDesc, null, null, excludeTitles, count);
    }

    /**
     * 个性化推荐（进阶版）：观看历史 + **用户自己写的评论（评分+文字）** + **评论配图**一起发给 AI。
     * 评论是用户口味的最强信号：打高分的题材多推同类，打低分吐槽的避开同类。
     * 有配图时走千问 VL 多模态（图片以 base64 发送）；VL 不可用自动回退纯文本，推荐不因图片失败而中断。
     * @param commentDesc 评论描述文本（片名+评分+评论文字，Service 层拼好），可为 null
     * @param images      评论配图（后端磁盘读出的 base64 Image），可为 null/空
     */
    public static String recommend(String historyDesc, String commentDesc,
                                   java.util.List<dev.langchain4j.data.image.Image> images,
                                   java.util.List<String> excludeTitles, int count) {
        String system = """
                你是「冬至放映厅」影视站的个性化推荐编辑，擅长根据用户的观影口味选片。
                只输出 JSON，不要输出任何解释、markdown 代码块标记或多余文字。""";

        StringBuilder user = new StringBuilder();
        if (historyDesc == null || historyDesc.isBlank()) {
            user.append("该用户是新用户，还没有观看记录，请推荐当下口碑好、受众广的电影和电视剧。");
        } else {
            user.append("该用户最近看过：").append(historyDesc)
                .append("。请分析他的口味（题材/类型/年代偏好），推荐他大概率会喜欢的其他影视作品。");
        }
        boolean hasComments = commentDesc != null && !commentDesc.isBlank();
        boolean hasImages = images != null && !images.isEmpty();
        if (hasComments) {
            user.append("该用户还发表过这些影评（10分制，分数代表他的真实好恶）：").append(commentDesc)
                .append("。影评比观看记录更能体现口味：高分好评的题材请多推同类佳作，低分差评的题材/风格请避开，")
                .append("评论文字里提到的喜好厌恶也要认真参考。");
        }
        if (hasImages) {
            user.append("随消息附上了 ").append(images.size())
                .append(" 张该用户评论时上传的配图（剧照/截图/海报），请结合图片内容理解他的审美偏好。");
        }
        user.append("共推荐 ").append(count).append(" 部，电影和电视剧都可以，按推荐程度从高到低排序。")
            .append("输出 JSON 数组，每个元素字段：")
            .append("title(片名)、type(movie 或 tv)、year(年份数字)、genre(类型如 科幻/悬疑/古装)、")
            .append("score(豆瓣评分数字，没有则给合理估计)、reason(个性化推荐理由，必须结合该用户看过的片")
            .append(hasComments ? "或他写过的影评" : "")
            .append("说明为什么推荐，40字内)。")
            .append("要求片名真实存在，不要编造。");
        if (excludeTitles != null && !excludeTitles.isEmpty()) {
            String joined = String.join("、", excludeTitles);
            if (joined.length() > 800) joined = joined.substring(0, 800);
            user.append("以下片名不要推荐：").append(joined).append("。");
        }

        String answer;
        if (hasImages) {
            try {
                answer = chatWithImages(system, user.toString(), images);
            } catch (Exception e) {
                // VL 渠道不支持/图片过大等：回退纯文本，保证推荐功能可用
                System.err.println("[Agent] 多模态推荐失败，回退纯文本：" + e.getMessage());
                answer = chat(system, user.toString());
            }
        } else {
            answer = chat(system, user.toString());
        }
        return extractJsonArray(answer);
    }

    /** 容错处理：剥掉模型可能包的 ```json 围栏 / 前后杂文字，只留 [...] 部分 */
    public static String extractJsonArray(String text) {
        if (text == null) return "[]";
        int start = text.indexOf('[');
        int end = text.lastIndexOf(']');
        if (start >= 0 && end > start) {
            return text.substring(start, end + 1);
        }
        return "[]";
    }
}
