package kg.newbuild.newbuild_check.service;

/**
 * Временный сбой ИИ (лимит запросов 429, перегрузка 503, таймаут).
 * Статья НЕ помечается как FAILED и будет повторно разобрана при следующем запуске.
 */
public class TransientAiException extends RuntimeException {
    public TransientAiException(String message, Throwable cause) {
        super(message, cause);
    }
}
