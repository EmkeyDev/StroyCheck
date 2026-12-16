package kg.newbuild.newbuild_check.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Защищает служебные адреса секретным токеном в заголовке X-Admin-Token.
 * Если ADMIN_TOKEN не задан, доступ закрыт полностью (безопасно по умолчанию).
 */
@Component
public class AdminGuardInterceptor implements HandlerInterceptor {

    @Value("${app.admin-token:}")
    private String adminToken;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true; // предварительный запрос браузера (CORS)
        }
        if (adminToken == null || adminToken.isBlank()) {
            deny(response, 503, "Админ-доступ не настроен");
            return false;
        }
        String given = request.getHeader("X-Admin-Token");
        if (given == null || !MessageDigest.isEqual(
                given.getBytes(StandardCharsets.UTF_8), adminToken.getBytes(StandardCharsets.UTF_8))) {
            deny(response, 401, "Нужен токен администратора");
            return false;
        }
        return true;
    }

    private void deny(HttpServletResponse response, int status, String message) throws Exception {
        response.setStatus(status);
        response.setContentType("text/plain;charset=UTF-8");
        response.getWriter().write(message);
    }
}
