package com.linfan.gaokao.recommend.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.linfan.gaokao.common.BizException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * DeepSeek（OpenAI 兼容）客户端。
 *
 * 只发送脱敏后的志愿条件/结构化评估数据，不发送姓名、手机号、账号等隐私字段。
 * 未配置 API Key 时 isConfigured()=false，AI 入口由前端隐藏，原推荐功能不受影响。
 */
@Component
public class DeepSeekClient {

    private static final Logger log = LoggerFactory.getLogger(DeepSeekClient.class);

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final int timeoutSeconds;
    private final int maxTokens;

    public DeepSeekClient(ObjectMapper objectMapper,
                          @Value("${ai.base-url:https://api.deepseek.com/v1}") String baseUrl,
                          @Value("${ai.api-key:}") String apiKey,
                          @Value("${ai.model:deepseek-chat}") String model,
                          @Value("${ai.timeout-seconds:120}") int timeoutSeconds,
                          @Value("${ai.max-tokens:8192}") int maxTokens) {
        this.objectMapper = objectMapper;
        this.baseUrl = baseUrl == null ? "" : baseUrl.replaceAll("/+$", "");
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model;
        this.timeoutSeconds = Math.max(10, timeoutSeconds);
        this.maxTokens = Math.max(200, maxTokens);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .build();
    }

    public boolean isConfigured() {
        return StringUtils.hasText(apiKey) && StringUtils.hasText(baseUrl);
    }

    public String model() {
        return model;
    }

    /**
     * 要求模型只返回 JSON 对象；返回解析后的 content 文本。
     */
    public String completeJson(String systemPrompt, String userPrompt) {
        if (!isConfigured()) {
            throw new BizException("AI 服务未配置，请在后端配置 DEEPSEEK_API_KEY");
        }
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", model);
            body.put("messages", List.of(
                    Map.of("role", "system", "content", systemPrompt),
                    Map.of("role", "user", "content", userPrompt)
            ));
            body.put("temperature", 0.1);
            body.put("max_tokens", maxTokens);
            body.put("response_format", Map.of("type", "json_object"));

            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/chat/completions"))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .header("Accept", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            objectMapper.writeValueAsString(body), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                String detail = response.body() == null ? "" : response.body();
                if (detail.length() > 300) {
                    detail = detail.substring(0, 300);
                }
                log.warn("DeepSeek HTTP {}: {}", response.statusCode(), detail);
                throw new BizException("AI 服务暂时不可用（HTTP " + response.statusCode() + "），请稍后重试");
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode content = root.path("choices").path(0).path("message").path("content");
            if (!content.isTextual() || !StringUtils.hasText(content.asText())) {
                throw new BizException("AI 返回内容为空，请稍后重试");
            }
            return content.asText();
        } catch (BizException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BizException("AI 请求被中断，请稍后重试");
        } catch (Exception e) {
            log.warn("DeepSeek 调用失败: {}", e.getMessage());
            throw new BizException("AI 服务连接失败，请稍后重试或使用手动筛选");
        }
    }
}
