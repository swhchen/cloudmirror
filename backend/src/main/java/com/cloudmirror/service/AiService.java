package com.cloudmirror.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * 调用 Python AI 服务（FastAPI，默认 8010）。
 *
 * <p>连不上 / 超时 / 非 200 一律降级为本地规则诊断——AI 挂了不影响主流程，
 * 但每一次失败都会带明确原因写进日志和返回值，排障时不用靠猜。
 */
@Service
public class AiService {

    private static final Logger log = LoggerFactory.getLogger(AiService.class);

    private final ObjectMapper mapper;
    private final String baseUrl;
    private final int timeoutSeconds;
    private final HttpClient client;

    public AiService(ObjectMapper mapper,
                     @Value("${cloudmirror.ai.base-url:http://127.0.0.1:8010}") String baseUrl,
                     @Value("${cloudmirror.ai.timeout-seconds:10}") int timeoutSeconds) {
        this.mapper = mapper;
        this.timeoutSeconds = Math.max(1, timeoutSeconds);
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)   // uvicorn 不支持 h2c 升级
                .connectTimeout(Duration.ofSeconds(2))
                .build();
    }

    /**
     * 调用 AI 诊断。
     *
     * @return 成功时 ok=true 并带模型名与耗时；失败时 ok=false 并带可读的失败原因
     */
    public AiCall diagnose(Map<String, Object> payload) {
        long start = System.currentTimeMillis();
        try {
            String body = mapper.writeValueAsString(payload);
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/ai/diagnose"))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = client.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            int elapsed = (int) (System.currentTimeMillis() - start);

            if (response.statusCode() != 200) {
                String reason = "AI 服务返回非 200：" + response.statusCode();
                log.warn("{}（baseUrl={}，耗时 {} ms）", reason, baseUrl, elapsed);
                return AiCall.fail(reason, elapsed);
            }
            JsonNode node = mapper.readTree(response.body());
            String content = node.path("content").asText("");
            if (content.isBlank()) {
                String reason = "AI 服务返回内容为空";
                log.warn("{}（baseUrl={}，耗时 {} ms）", reason, baseUrl, elapsed);
                return AiCall.fail(reason, elapsed);
            }
            String source = node.path("source").asText("fallback");
            String model = node.path("model").asText("");
            // Python 侧自己降级时会把原因放在 error 里，这里透传，便于前端提示「为什么不是模型结论」
            String degradedReason = node.path("error").asText("");
            log.info("AI 诊断成功：source={} model={} 耗时 {} ms", source,
                    model.isBlank() ? "-" : model, elapsed);
            return new AiCall(true, source, content, model, elapsed,
                    degradedReason.isBlank() ? null : degradedReason);
        } catch (HttpConnectTimeoutException e) {
            return fail("连接 AI 服务超时（" + baseUrl + "）", start);
        } catch (HttpTimeoutException e) {
            return fail("AI 服务响应超时（超过 " + timeoutSeconds + " 秒）", start);
        } catch (java.net.ConnectException e) {
            return fail("连不上 AI 服务（" + baseUrl + "），请确认 8010 端口已启动", start);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return fail("调用 AI 服务被中断", start);
        } catch (Exception e) {
            return fail("调用 AI 服务失败：" + e.getClass().getSimpleName() + " " + e.getMessage(), start);
        }
    }

    /**
     * 探测 AI 服务当前模式：在线与否、有没有接真实模型。
     *
     * <p>前端据此提示「规则诊断 / 模型诊断」，避免把规则兜底当成模型结论。
     */
    public Map<String, Object> health() {
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("baseUrl", baseUrl);
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/ai/health"))
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonNode node = mapper.readTree(response.body());
            out.put("reachable", response.statusCode() == 200);
            out.put("llm", node.path("llm").asText("unknown"));
            out.put("model", node.path("model").isNull() ? null : node.path("model").asText(null));
        } catch (Exception e) {
            out.put("reachable", false);
            out.put("llm", "unknown");
            out.put("model", null);
            out.put("reason", e.getClass().getSimpleName() + " " + e.getMessage());
        }
        return out;
    }

    private AiCall fail(String reason, long start) {
        int elapsed = (int) (System.currentTimeMillis() - start);
        log.warn("{}（已降级为本地规则诊断，耗时 {} ms）", reason, elapsed);
        return AiCall.fail(reason, elapsed);
    }

    /**
     * @param ok             true = 拿到了可用内容（可能是 Python 侧 LLM，也可能是 Python 侧规则兜底）
     * @param model          实际模型名（规则兜底时为空）
     * @param failureReason  失败 / 降级原因，成功且未降级时为 null
     */
    public record AiCall(boolean ok, String source, String content, String model,
                         int latencyMs, String failureReason) {

        public static AiCall fail(String reason, int latencyMs) {
            return new AiCall(false, "local-fallback", "", "", latencyMs, reason);
        }
    }
}