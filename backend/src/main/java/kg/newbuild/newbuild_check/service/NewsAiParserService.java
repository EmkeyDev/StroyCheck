package kg.newbuild.newbuild_check.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import kg.newbuild.newbuild_check.dto.ParsedNewsDraft;
import kg.newbuild.newbuild_check.entity.NewsArticle;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Service
public class NewsAiParserService {

    private static final int MAX_ATTEMPTS = 3;
    private static final int MAX_TEXT_CHARS = 3500;

    private final RestClient http;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${gemini.api-key:}")
    private String apiKey;

    @Value("${gemini.model}")
    private String model;

    public NewsAiParserService() {
        // Без таймаутов запрос к ИИ мог висеть бесконечно
        var factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        factory.setReadTimeout(Duration.ofSeconds(45));
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank();
    }

    public ParsedNewsDraft parseNewsArticle(NewsArticle article, List<String> knownComplexHints) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("Не задана переменная GEMINI_API_KEY");
        }

        String hints = knownComplexHints.isEmpty()
                ? "список пуст"
                : String.join(" | ", knownComplexHints);

        String text = article.getRawText() == null ? "" : article.getRawText();
        if (text.length() > MAX_TEXT_CHARS) {
            text = text.substring(0, MAX_TEXT_CHARS);
        }

        String prompt = """
        Ты аналитик данных по новостройкам и строительству в Бишкеке.
        Проанализируй новость и верни ТОЛЬКО валидный JSON без пояснений и markdown-блоков.
        Если новость не касается жилых комплексов, строек, застройщиков, разрешений, штрафов или нарушений стройнорм — верни relevantToConstruction: false.
        Вес reasonWeight ставь от 0 до 50 (0 — без выявленного риска, 10–20 — замечание/задержка/спор, 30–50 — серьёзное нарушение, остановка работ, предписание, чёрный список).

        Схема JSON:
        {
          "relevantToConstruction": true,
          "complexName": "название ЖК или объекта из текста (или null)",
          "address": "адрес из текста (или null)",
          "extractedFacts": "краткая выжимка фактов из новости (1-2 предложения)",
          "reasonText": "формулировка замечания для покупателя или пустая строка",
          "reasonWeight": 0,
          "managerQuestion": "конкретный вопрос менеджеру/застройщику по фактам новости",
          "suggestedInBlacklist": null,
          "suggestedPermitStatus": null,
          "suggestedGeoViolation": null,
          "confidence": 0.75
        }

        Подсказки по известным объектам из базы: %s

        Заголовок: %s
        Текст новости: %s
        """.formatted(hints, article.getTitle() == null ? "" : article.getTitle(), text);

        // responseMimeType=application/json заставляет модель вернуть чистый JSON (без ```json и пояснений)
        Map<String, Object> body = Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                "generationConfig", Map.of(
                        "responseMimeType", "application/json",
                        "temperature", 0.1
                )
        );

        String rawJson = callWithRetry(body, article.getId());

        try {
            if (rawJson.startsWith("```")) {
                rawJson = rawJson.replaceFirst("^```(?:json)?\\s*", "")
                        .replaceFirst("\\s*```$", "")
                        .trim();
            }

            JsonNode tree = objectMapper.readTree(rawJson);
            if (tree.isArray() && !tree.isEmpty()) {
                tree = tree.get(0); // иногда модель оборачивает ответ в массив
            }

            boolean relevant = tree.path("relevantToConstruction").asBoolean(false);
            String complexName = textOrNull(tree.get("complexName"));
            String address = textOrNull(tree.get("address"));
            String extractedFacts = textOrDefault(tree.get("extractedFacts"),
                    article.getTitle() != null && !article.getTitle().isBlank() ? article.getTitle() : "Факты уточняются");
            String reasonText = textOrDefault(tree.get("reasonText"), "");
            int reasonWeight = Math.max(0, Math.min(50, tree.path("reasonWeight").asInt(0)));
            String managerQuestion = textOrNull(tree.get("managerQuestion"));

            Boolean suggestedBlacklist = tree.hasNonNull("suggestedInBlacklist")
                    ? tree.get("suggestedInBlacklist").asBoolean()
                    : null;
            String suggestedPermit = textOrNull(tree.get("suggestedPermitStatus"));
            String suggestedGeo = textOrNull(tree.get("suggestedGeoViolation"));

            BigDecimal confidence = null;
            if (tree.hasNonNull("confidence")) {
                double cVal = Math.max(0.0, Math.min(1.0, tree.get("confidence").asDouble(0.5)));
                confidence = BigDecimal.valueOf(cVal).setScale(3, RoundingMode.HALF_UP);
            }

            return new ParsedNewsDraft(
                    relevant, complexName, address, extractedFacts, reasonText,
                    reasonWeight, managerQuestion, suggestedBlacklist,
                    suggestedPermit, suggestedGeo, confidence
            );
        } catch (Exception ex) {
            log.warn("Не удалось прочитать JSON от Gemini (articleId={}): {}", article.getId(), ex.getMessage());
            throw new IllegalStateException("ИИ вернул неразбираемый ответ: " + ex.getMessage(), ex);
        }
    }

    /** Запрос к Gemini с повторами при 429/503/таймауте. Возвращает текст ответа модели. */
    private String callWithRetry(Map<String, Object> body, Long articleId) {
        RuntimeException last = null;

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                Map<?, ?> resp = http.post()
                        .uri("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent")
                        .header("x-goog-api-key", apiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(Map.class);

                return extractText(resp);

            } catch (RestClientResponseException ex) {
                int status = ex.getStatusCode().value();
                String details = status + " " + shorten(ex.getResponseBodyAsString());
                log.warn("Gemini {} (статья {}, попытка {}/{})", details, articleId, attempt, MAX_ATTEMPTS);

                if (status == 429 || status == 500 || status == 503 || status == 504) {
                    last = new TransientAiException("Gemini временно недоступен: " + details, ex);
                    sleep(attempt * 5_000L); // 5 с, 10 с, 15 с
                } else if (status == 401 || status == 403 || status == 404) {
                    // Проблема не в статье, а в настройках: ключ (401/403) или имя модели (404).
                    // Повторы бессмысленны, статью не «сжигаем» — останется в очереди до исправления.
                    throw new TransientAiException(
                            "Проверьте GEMINI_API_KEY и GEMINI_MODEL (модель: " + model + "): " + details, ex);
                } else {
                    // 400 и прочее — проблема именно в этом запросе/тексте
                    throw new IllegalStateException("Gemini отклонил запрос: " + details, ex);
                }
            } catch (ResourceAccessException ex) {
                log.warn("Gemini недоступен/таймаут (статья {}, попытка {}/{}): {}", articleId, attempt, MAX_ATTEMPTS, ex.getMessage());
                last = new TransientAiException("Таймаут или сеть: " + ex.getMessage(), ex);
                sleep(attempt * 3_000L);
            }
        }
        throw last != null ? last : new TransientAiException("Gemini не ответил", null);
    }

    private static String extractText(Map<?, ?> resp) {
        if (resp == null) {
            throw new IllegalStateException("Пустой ответ от Gemini");
        }
        List<?> candidates = (List<?>) resp.get("candidates");
        if (candidates == null || candidates.isEmpty()) {
            // чаще всего — сработал фильтр безопасности (promptFeedback.blockReason)
            throw new IllegalStateException("Нет кандидатов в ответе Gemini: " + shorten(String.valueOf(resp.get("promptFeedback"))));
        }
        Map<?, ?> content = (Map<?, ?>) ((Map<?, ?>) candidates.get(0)).get("content");
        List<?> parts = content == null ? null : (List<?>) content.get("parts");
        if (parts == null || parts.isEmpty()) {
            throw new IllegalStateException("Нет частей текста в ответе Gemini");
        }
        return parts.stream()
                .map(p -> ((Map<?, ?>) p).get("text"))
                .filter(Objects::nonNull)
                .map(Object::toString)
                .collect(Collectors.joining())
                .trim();
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    private static String shorten(String s) {
        if (s == null) return "";
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() > 300 ? t.substring(0, 300) + "…" : t;
    }

    private static String textOrNull(JsonNode node) {
        if (node == null || node.isNull()) return null;
        String s = node.asText().trim();
        return s.isEmpty() || "null".equalsIgnoreCase(s) ? null : s;
    }

    private static String textOrDefault(JsonNode node, String def) {
        String s = textOrNull(node);
        return s == null ? def : s;
    }
}
