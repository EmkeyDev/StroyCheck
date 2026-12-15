package kg.newbuild.newbuild_check.service;

import kg.newbuild.newbuild_check.dto.Reason;
import kg.newbuild.newbuild_check.dto.Report;
import kg.newbuild.newbuild_check.entity.Complex;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class GeminiService {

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
                Ты помощник покупателя квартиры в новостройке в Бишкеке.
                Объясни простым языком, что означает оценка риска объекта, и на что обратить внимание перед покупкой.
                Правила: 2-3 коротких предложения; опирайся ТОЛЬКО на данные ниже, ничего не выдумывай;
                не обвиняй компании и не называй их мошенниками, пиши «по данным источника»;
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

        Map<?, ?> resp = http.post()
                .uri("https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent")
                .header("x-goog-api-key", apiKey)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body)
                .retrieve()
                .body(Map.class);

        List<?> candidates = (List<?>) resp.get("candidates");
        Map<?, ?> content = (Map<?, ?>) ((Map<?, ?>) candidates.get(0)).get("content");
        List<?> parts = (List<?>) content.get("parts");
        StringBuilder sb = new StringBuilder();
        for (Object p : parts) {
            Object t = ((Map<?, ?>) p).get("text");
            if (t != null) sb.append(t);
        }
        return sb.toString().trim();
    }
}