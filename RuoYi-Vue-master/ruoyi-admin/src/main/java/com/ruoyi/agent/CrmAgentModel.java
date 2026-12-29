package com.ruoyi.agent;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.Proxy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.ruoyi.common.exception.ServiceException;

@Component
class CrmAgentModel {
    static final int MAX_CONTEXT_BYTES = 750_000;
    static final String CHAT = "compatible";
    static final String OPENAI_CHAT = "openai-chat";
    static final String RESPONSES = "openai-responses";
    private static final String OFFICIAL = "https://api.openai.com";
    private static final Logger LOG = LoggerFactory.getLogger(CrmAgentModel.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    record Profile(String protocol, String base, String model, String key, String policy) {
        @Override
        public String toString() {
            return "AI 模型 " + model;
        }
    }
    record Tool(String name, String description, JSONObject schema) {}
    record Call(String id, String name, String arguments) {}
    record Reply(String text, List<Call> calls) {}

    private static final class RateLimit extends RuntimeException {
        final int retryMillis;

        RateLimit(String message, int retryMillis) {
            super(message);
            this.retryMillis = retryMillis;
        }
    }

    @Value("${crm.agent.model-origins:https://api.openai.com,http://10.168.165.50:3300}")
    private String allowedOrigins;
    @Value("${crm.agent.key-encryption:}")
    private String encryptionKey;

    String endpoint(String protocol, String value) {
        if (!Set.of(CHAT, OPENAI_CHAT, RESPONSES).contains(protocol)) {
            throw new ServiceException("请选择有效的模型接入类型");
        }
        String url = CHAT.equals(protocol) ? value.trim() : OFFICIAL + "/v1";
        try {
            URI uri = URI.create(url);
            String origin = uri.getScheme().toLowerCase(Locale.ROOT) + "://" + uri.getRawAuthority().toLowerCase(Locale.ROOT);
            String path = uri.getRawPath().replaceAll("/+$", "");
            boolean approved = Arrays.stream(allowedOrigins.split(",")).anyMatch(x -> x.trim().equalsIgnoreCase(origin));
            boolean secure = "https".equalsIgnoreCase(uri.getScheme()) ||
                ("http".equalsIgnoreCase(uri.getScheme()) && uri.getHost().matches(
                    "(10|127)\\.\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}|192\\.168\\.\\d{1,3}\\.\\d{1,3}|172\\.(1[6-9]|2[0-9]|3[01])\\.\\d{1,3}\\.\\d{1,3}"));
            if (!approved || !secure || uri.getHost() == null || uri.getUserInfo() != null
                || uri.getQuery() != null || uri.getFragment() != null || !path.matches("(/[A-Za-z0-9_-]+)*")) {
                throw new IllegalArgumentException();
            }
            return origin + (path.endsWith("/v1") ? path : path + "/v1");
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new ServiceException("模型地址不在部署许可范围内，或 Base URL 格式无效");
        }
    }

    String seal(String secret) {
        if (secret.length() > 1000 || secret.isBlank() || secret.chars().anyMatch(Character::isISOControl)) {
            throw new ServiceException("API Key 格式无效");
        }
        byte[] iv = new byte[12];
        RANDOM.nextBytes(iv);
        byte[] ciphertext = crypt(Cipher.ENCRYPT_MODE, iv, secret.getBytes(StandardCharsets.UTF_8));
        return Base64.getEncoder().encodeToString(iv) + "." + Base64.getEncoder().encodeToString(ciphertext);
    }

    String open(String value) {
        String[] parts = value.split("\\.", -1);
        if (parts.length != 2) throw new ServiceException("模型密钥配置无效");
        try {
            return new String(crypt(Cipher.DECRYPT_MODE, Base64.getDecoder().decode(parts[0]),
                Base64.getDecoder().decode(parts[1])), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            throw new ServiceException("模型密钥配置无效");
        }
    }

    private byte[] crypt(int mode, byte[] iv, byte[] input) {
        try {
            byte[] key = Base64.getDecoder().decode(encryptionKey.trim());
            if (key.length != 32) throw new IllegalArgumentException();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(mode, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
            return cipher.doFinal(input);
        } catch (IllegalArgumentException | GeneralSecurityException ex) {
            throw new ServiceException("请部署有效的 CRM_AGENT_KEY_ENCRYPTION 密钥，并检查模型凭据");
        }
    }

    List<String> models(Profile profile) {
        JSONArray data = request(URI.create(profile.base() + "/models"), profile.key(), null).getJSONArray("data");
        if (data == null) throw new ServiceException("模型接口未返回有效的模型列表");
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < Math.min(data.size(), 500); i++) {
            JSONObject item = data.getJSONObject(i);
            if (item != null && item.getString("id") != null) ids.add(item.getString("id"));
        }
        return ids;
    }

    Exchange exchange(Profile profile, String system, List<Map<String, String>> messages, List<Tool> tools) {
        return new Exchange(profile, system, messages, tools);
    }

    final class Exchange {
        private final Profile profile;
        private final String instructions;
        private final boolean responses;
        private final JSONArray history = new JSONArray();
        private final JSONArray tools = new JSONArray();
        private long runId;
        private int round;
        private int toolBytes;
        private BooleanSupplier running = () -> true;

        Exchange(Profile profile, String instructions, List<Map<String, String>> messages, List<Tool> specs) {
            this.profile = profile;
            this.instructions = instructions;
            responses = RESPONSES.equals(profile.protocol());
            if (!responses) history.add(Map.of("role", "system", "content", instructions));
            history.addAll(messages);
            for (Tool tool : specs) {
                JSONObject function = JSONObject.of("name", tool.name(), "description", tool.description(),
                    "parameters", tool.schema());
                if (responses) {
                    function.put("type", "function");
                    function.put("strict", false);
                    tools.add(function);
                } else {
                    tools.add(JSONObject.of("type", "function", "function", function));
                }
            }
        }

        Exchange forRun(long id, BooleanSupplier active) {
            runId = id;
            running = active;
            return this;
        }

        Reply next() {
            return next(true, 0);
        }

        Reply nextWithin(int timeoutMillis) {
            return next(true, timeoutMillis);
        }

        Reply finish(String message) {
            history.add(Map.of("role", "user", "content", message));
            return next(false, 0);
        }

        private Reply next(boolean allowTools, int timeoutMillis) {
            JSONObject payload = body(allowTools);
            byte[] bytes = JSON.toJSONBytes(payload);
            URI uri = URI.create(profile.base() + (responses ? "/responses" : "/chat/completions"));
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis == 0 ? 50_000 : timeoutMillis);
            round++;
            for (int attempt = 1; ; attempt++) {
                try {
                    if (!running.getAsBoolean()) throw new ServiceException("任务已取消");
                    int remaining = (int) Math.max(1, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()));
                    JSONObject reply = requestOnce(uri, profile.key(), payload, bytes, remaining);
                    JSONObject usage = reply != null && reply.get("usage") instanceof JSONObject json ? json : null;
                    if (runId != 0) LOG.info("AI 核查模型用量 run={} round={} attempt={} model={} request_bytes={} tool_bytes={} input_tokens={} output_tokens={} cached_input_tokens={}",
                        runId, round, attempt, diagnosticToken(profile.model()), bytes.length, toolBytes,
                        usageCount(usage, "prompt_tokens", "input_tokens"), usageCount(usage, "completion_tokens", "output_tokens"),
                        cachedInputTokens(usage));
                    return responses ? responseReply(reply) : chatReply(reply);
                } catch (RateLimit ex) {
                    boolean retry = attempt == 1 && ex.retryMillis >= 0
                        && System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(ex.retryMillis + 1000) < deadline;
                    LOG.info("AI 核查模型限流 run={} round={} attempt={} request_bytes={} tool_bytes={} retry={}",
                        runId, round, attempt, bytes.length, toolBytes, retry);
                    if (!retry) throw new ServiceException(ex.getMessage());
                    try {
                        Thread.sleep(ex.retryMillis);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new ServiceException("任务已取消");
                    }
                }
            }
        }

        int contextBytes() {
            return body(true).toJSONString().getBytes(StandardCharsets.UTF_8).length;
        }

        private JSONObject body(boolean allowTools) {
            JSONObject body = JSONObject.of("model", profile.model());
            if (!tools.isEmpty()) {
                body.put("tools", tools);
                if (!allowTools) body.put("tool_choice", "none");
            }
            if (responses) {
                body.put("input", history);
                body.put("instructions", instructions);
                body.put("store", false);
                body.put("include", List.of("reasoning.encrypted_content"));
                body.put("max_output_tokens", 6000);
            } else {
                body.put("messages", history);
                if (CHAT.equals(profile.protocol()) && "deepseek-v4-pro".equalsIgnoreCase(profile.model())) {
                    body.put("max_tokens", 8192);
                }
            }
            return body;
        }

        private Reply chatReply(JSONObject payload) {
            JSONArray choices = payload.getJSONArray("choices");
            if (choices == null || choices.isEmpty()) throw new ServiceException("模型未返回有效的对话结果");
            JSONObject choice = choices.getJSONObject(0);
            JSONObject message = choice.getJSONObject("message");
            if (message == null || "length".equals(choice.getString("finish_reason"))) {
                throw new ServiceException("模型响应不完整，请缩小分析范围");
            }
            List<Call> calls = new ArrayList<>();
            JSONArray pending = message.getJSONArray("tool_calls");
            if (pending != null) {
                for (int i = 0; i < pending.size(); i++) {
                    JSONObject item = pending.getJSONObject(i);
                    JSONObject function = item.getJSONObject("function");
                    calls.add(new Call(item.getString("id"), function.getString("name"), function.getString("arguments")));
                }
            }
            history.add(message);
            return new Reply(message.getString("content"), calls);
        }

        private Reply responseReply(JSONObject payload) {
            JSONArray output = payload.getJSONArray("output");
            if (output == null || !"completed".equals(payload.getString("status"))) {
                throw new ServiceException("模型响应不完整，请缩小分析范围");
            }
            List<Call> calls = new ArrayList<>();
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < output.size(); i++) {
                JSONObject item = output.getJSONObject(i);
                if ("function_call".equals(item.getString("type"))) {
                    calls.add(new Call(item.getString("call_id"), item.getString("name"), item.getString("arguments")));
                    history.add(item);
                } else if ("message".equals(item.getString("type"))) {
                    JSONArray content = item.getJSONArray("content");
                    if (content != null) {
                        for (int j = 0; j < content.size(); j++) {
                            JSONObject part = content.getJSONObject(j);
                            if ("output_text".equals(part.getString("type"))) text.append(part.getString("text"));
                        }
                    }
                    history.add(item);
                } else if ("reasoning".equals(item.getString("type")) && item.containsKey("encrypted_content")) {
                    history.add(item);
                }
            }
            return new Reply(text.toString(), calls);
        }

        void result(Call call, String output) {
            toolBytes += output.getBytes(StandardCharsets.UTF_8).length;
            history.add(responses
                ? JSONObject.of("type", "function_call_output", "call_id", call.id(), "output", output)
                : JSONObject.of("role", "tool", "tool_call_id", call.id(), "content", output));
        }
    }

    static JSONObject request(URI uri, String key, JSONObject payload) {
        try {
            return requestOnce(uri, key, payload, payload == null ? null : JSON.toJSONBytes(payload), 0);
        } catch (RateLimit ex) {
            throw new ServiceException(ex.getMessage());
        }
    }

    private static JSONObject requestOnce(URI uri, String key, JSONObject payload, byte[] body, int timeoutMillis) {
        HttpURLConnection connection = null;
        int requestBytes = 0;
        try {
            connection = (HttpURLConnection) uri.toURL().openConnection(Proxy.NO_PROXY);
            connection.setInstanceFollowRedirects(false);
            int connectMillis = timeoutMillis == 0 ? 5000 : Math.max(1, Math.min(4000, timeoutMillis / 5));
            connection.setConnectTimeout(connectMillis);
            connection.setReadTimeout(timeoutMillis == 0 ? 45000 : Math.max(1, timeoutMillis - connectMillis));
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "CRM-Audit-Agent");
            if (key != null) connection.setRequestProperty("Authorization", "Bearer " + key);
            if (body != null) {
                if (body.length > MAX_CONTEXT_BYTES) throw new ServiceException("模型上下文超出单次限制");
                requestBytes = body.length;
                connection.setRequestMethod("POST");
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(body.length);
                connection.setRequestProperty("Content-Type", "application/json");
                try (var stream = connection.getOutputStream()) {
                    stream.write(body);
                }
            }
            int status = connection.getResponseCode();
            if (status != 200) {
                if (status == 429) {
                    String retryHeader = connection.getHeaderField("Retry-After");
                    long retryAfter = retryAfterSeconds(retryHeader);
                    String requestId = diagnosticToken(connection.getHeaderField("x-request-id"));
                    if (requestId == null) requestId = diagnosticToken(connection.getHeaderField("request-id"));
                    String code = diagnosticToken(remoteErrorCode(connection));
                    Object maxTokens = payload == null ? null : payload.getOrDefault("max_tokens", payload.get("max_output_tokens"));
                    LOG.warn("模型请求 HTTP 429，接口={}，模型={}，请求字节数={}，输出 token 上限={}，错误码={}，请求 ID={}，重试等待秒数={}",
                        uri.getPath().substring(uri.getPath().lastIndexOf('/') + 1),
                        payload == null ? null : diagnosticToken(payload.getString("model")), requestBytes, maxTokens, code, requestId,
                        retryAfter < 0 ? null : retryAfter);
                    String delay = retryAfter < 0 ? "，请稍后重试或检查模型渠道额度" : "，服务建议等待 " + retryAfter + " 秒后再试";
                    long retrySeconds = retryHeader == null ? 1 : retryAfter;
                    boolean transientLimit = code != null && Set.of("rate_limit_exceeded", "too_many_requests", "rate_limit_reached", "rate_limit_error").contains(code);
                    throw new RateLimit("远程模型接口返回 HTTP 429（限流或额度限制）" + delay
                        + (code == null ? "" : "，错误码 " + code) + (requestId == null ? "" : "，请求 ID " + requestId),
                        transientLimit && retrySeconds >= 0 && retrySeconds <= 5 ? (int) retrySeconds * 1000 : -1);
                }
                if ((status == 404 || status == 503) && payload != null && payload.containsKey("model")
                    && "model_not_found".equals(remoteErrorCode(connection))) {
                    throw new ServiceException("模型接口未找到该模型或没有可用渠道，请重新拉取模型列表并核对模型 ID（HTTP " + status + "）");
                }
                throw new ServiceException("远程接口返回 HTTP " + status);
            }
            try (InputStream stream = connection.getInputStream()) {
                byte[] bytes = stream.readNBytes(1_000_001);
                if (bytes.length > 1_000_000) throw new ServiceException("远程接口响应过大");
                return JSON.parseObject(new String(bytes, StandardCharsets.UTF_8));
            }
        } catch (IOException ex) {
            throw new ServiceException("远程接口连接失败或超时");
        } catch (com.alibaba.fastjson2.JSONException ex) {
            throw new ServiceException("远程接口未返回有效的 JSON");
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static String diagnosticToken(String value) {
        return value != null && value.matches("[A-Za-z0-9_.:-]{1,100}") ? value : null;
    }

    private static long retryAfterSeconds(String value) {
        if (value == null) return -1;
        if (value.matches("[0-9]{1,7}")) return Long.parseLong(value);
        try {
            long millis = Duration.between(ZonedDateTime.now(), ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME)).toMillis();
            return millis <= 0 ? 0 : (millis + 999) / 1000;
        } catch (DateTimeParseException ex) {
            return -1;
        }
    }

    private static Number usageCount(JSONObject usage, String first, String second) {
        if (usage == null) return null;
        Object value = usage.get(first);
        if (!(value instanceof Number)) value = usage.get(second);
        return value instanceof Number number ? number : null;
    }

    private static Number cachedInputTokens(JSONObject usage) {
        Number count = usageCount(usage, "prompt_cache_hit_tokens", "cache_read_input_tokens");
        if (count != null || usage == null) return count;
        Object details = usage.getOrDefault("prompt_tokens_details", usage.get("input_tokens_details"));
        return details instanceof JSONObject json ? usageCount(json, "cached_tokens", "cached_tokens") : null;
    }

    private static String remoteErrorCode(HttpURLConnection connection) {
        try (InputStream stream = connection.getErrorStream()) {
            if (stream == null) return null;
            JSONObject error = JSON.parseObject(new String(stream.readNBytes(4096), StandardCharsets.UTF_8));
            JSONObject detail = error == null ? null : error.getJSONObject("error");
            return detail == null ? null : detail.getString("code", detail.getString("type"));
        } catch (IOException | com.alibaba.fastjson2.JSONException ex) {
            return null;
        }
    }
}

