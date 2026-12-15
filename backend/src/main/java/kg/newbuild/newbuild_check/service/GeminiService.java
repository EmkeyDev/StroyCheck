package kg.newbuild.newbuild_check.service;

import kg.newbuild.newbuild_check.dto.Reason;
import kg.newbuild.newbuild_check.dto.Report;
import kg.newbuild.newbuild_check.entity.Complex;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
public class GeminiService {

    private static final String FALLBACK_SUMMARY =
            "Пояснение от ИИ временно недоступно из-за нагрузки на сервис. Попробуйте обновить пояснение позже.";

    private final RestClient http = RestClient.create();

    @Value("${gemini.api-key:}")
    private String apiKey;

    @Value("${gemini.model}")
    private String model;

    public String summarize(Complex c, Report r) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("Не задана переменная GEMINI_API_KEY");
        }

        String level = switch (r.level()) {
            case "HIGH" -> "высокий";
            case "MEDIUM" -> "средний";
            default -> "низкий";
        };
        String reasons = r.reasons().isEmpty()
                ? "замечаний не найдено"
                : r.reasons().stream().map(Reason::text).collect(Collectors.joining("; "));

        String prompt = """
        Ты спокойный и нейтральный помощник покупателя квартиры в новостройке в Бишкеке.
        Объясни простыми словами без сгущения красок и драмы, что означает текущая оценка
        и какие моменты стоит уточнить перед покупкой.
        Правила: 2-3 коротких предложения; опирайся ТОЛЬКО на данные ниже, ничего не выдумывай;
        не пугай, не драматизируй и не выноси приговор; пиши спокойно и по делу,
        используя формулировки «по данным источника»;
        если риск низкий, напомни, что это не гарантия, а проверка по открытым источникам.
        Без списков и заголовков.

        Объект: %s
        Адрес: %s
        Уровень риска: %s (%d из 100)
        Факты из источника: %s
        Найденные причины: %s
        """.formatted(c.getName(), c.getAddress(), level, r.score(), c.getRawFacts(), reasons);

        Map<String, Object> body = Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))));

        int maxAttempts = 3;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                Map<?, ?> resp = http.post()
                        .uri("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent")
                        .header("x-goog-api-key", apiKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(body)
                        .retrieve()
                        .body(Map.class);

                if (resp == null) {
                    return FALLBACK_SUMMARY;
                }

                List<?> candidates = (List<?>) resp.get("candidates");
                if (candidates == null || candidates.isEmpty()) {
                    return FALLBACK_SUMMARY;
                }

                Map<?, ?> content = (Map<?, ?>) ((Map<?, ?>) candidates.get(0)).get("content");
                if (content == null) {
                    return FALLBACK_SUMMARY;
                }

                List<?> parts = (List<?>) content.get("parts");
                if (parts == null || parts.isEmpty()) {
                    return FALLBACK_SUMMARY;
                }

                StringBuilder sb = new StringBuilder();
                for (Object p : parts) {
                    Object t = ((Map<?, ?>) p).get("text");
                    if (t != null) sb.append(t);
                }
                String result = sb.toString().trim();
                return result.isEmpty() ? FALLBACK_SUMMARY : result;

            } catch (RestClientResponseException ex) {
                int status = ex.getStatusCode().value();
                boolean retryable = status == 503 || status == 429;
                log.warn("Gemini вернул {} (попытка {}/{}): {}", status, attempt, maxAttempts, ex.getMessage());

                if (retryable && attempt < maxAttempts) {
                    try {
                        Thread.sleep(attempt * 1000L);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return FALLBACK_SUMMARY;
                    }
                } else {
                    return FALLBACK_SUMMARY;
                }
            } catch (Exception ex) {
                log.warn("Ошибка вызова Gemini (попытка {}/{}): {}", attempt, maxAttempts, ex.getMessage());
                if (attempt >= maxAttempts) {
                    return FALLBACK_SUMMARY;
                }
            }
        }

        return FALLBACK_SUMMARY;
    }

    public boolean isFallback(String summary) {
        return summary == null || summary.isBlank() || FALLBACK_SUMMARY.equals(summary);
    }
}