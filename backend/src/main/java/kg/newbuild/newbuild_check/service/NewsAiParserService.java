package kg.newbuild.newbuild_check.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import kg.newbuild.newbuild_check.dto.ParsedNewsDraft;
import kg.newbuild.newbuild_check.entity.NewsArticle;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Service
public class NewsAiParserService {

    private final RestClient http = RestClient.create();
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${gemini.api-key:}")
    private String apiKey;

    @Value("${gemini.model}")
    private String model;

    public ParsedNewsDraft parseNewsArticle(NewsArticle article, List<String> knownComplexHints) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("Не задана переменная GEMINI_API_KEY");
        }

        String hints = knownComplexHints.isEmpty()
                ? "список пуст"
                : String.join(" | ", knownComplexHints);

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
        """.formatted(
                hints,
                article.getTitle() == null ? "" : article.getTitle(),
                article.getRawText()
        );

        Map<String, Object> body = Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))));

        try {
            Map<?, ?> resp = http.post()
                    .uri("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent")
                    .header("x-goog-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(Map.class);

            if (resp == null) {
                throw new IllegalStateException("Пустой ответ от Gemini");
            }
            List<?> candidates = (List<?>) resp.get("candidates");
            if (candidates == null || candidates.isEmpty()) {
                throw new IllegalStateException("Нет кандидатов в ответе Gemini");
            }
            Map<?, ?> content = (Map<?, ?>) ((Map<?, ?>) candidates.get(0)).get("content");
            List<?> parts = content == null ? null : (List<?>) content.get("parts");
            if (parts == null || parts.isEmpty()) {
                throw new IllegalStateException("Нет частей текста в ответе Gemini");
            }

            String rawJson = parts.stream()
                    .map(p -> ((Map<?, ?>) p).get("text"))
                    .filter(Objects::nonNull)
                    .map(Object::toString)
                    .collect(Collectors.joining())
                    .trim();

            if (rawJson.startsWith("```")) {
                rawJson = rawJson.replaceFirst("^```(?:json)?\\s*", "")
                        .replaceFirst("\\s*```$", "")
                        .trim();
            }

            JsonNode tree = objectMapper.readTree(rawJson);
            boolean relevant = tree.path("relevantToConstruction").asBoolean(false);
            String complexName = textOrNull(tree.get("complexName"));
            String address = textOrNull(tree.get("address"));
            String extractedFacts = textOrDefault(tree.get("extractedFacts"),
                    article.getTitle() != null ? article.getTitle() : "Факты уточняются");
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
            log.warn("Не удалось распарсить новость через Gemini (articleId={}): {}", article.getId(), ex.getMessage());
            throw new IllegalStateException("Ошибка ИИ-разбора новости: " + ex.getMessage(), ex);
        }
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