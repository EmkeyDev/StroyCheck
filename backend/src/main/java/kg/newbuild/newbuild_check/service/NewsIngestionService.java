package kg.newbuild.newbuild_check.service;

import kg.newbuild.newbuild_check.dto.ParsedNewsDraft;
import kg.newbuild.newbuild_check.entity.Complex;
import kg.newbuild.newbuild_check.entity.ModerationItem;
import kg.newbuild.newbuild_check.entity.NewsArticle;
import kg.newbuild.newbuild_check.entity.NewsSource;
import kg.newbuild.newbuild_check.repository.ComplexRepository;
import kg.newbuild.newbuild_check.repository.ModerationItemRepository;
import kg.newbuild.newbuild_check.repository.NewsArticleRepository;
import kg.newbuild.newbuild_check.repository.NewsSourceRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Сбор новостей и разбор их ИИ.
 *
 * ВАЖНО: метод цикла намеренно БЕЗ @Transactional. Раньше весь цикл (десятки HTTP-запросов к сайтам
 * и к Gemini) шёл в одной транзакции: одна ошибка БД «ломала» все остальные сохранения, а в конце
 * вся работа откатывалась. Теперь каждое сохранение независимо.
 */
@Slf4j
@Service
public class NewsIngestionService {

    /** Дешёвый фильтр до обращения к ИИ: экономит лимит запросов Gemini. */
    private static final Pattern LOOKS_LIKE_CONSTRUCTION = Pattern.compile(
            "(\\bжк\\b|жило[йгм]\\s+комплекс|жилых\\s+комплекс|новостро|застройщ|строительств|строител"
                    + "|дольщик|долгостро|многоквартир|самострой|госстро|минстро|стройнадзор|недвижимост|квартир|котлован)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS);

    private static final Pattern ANCHOR = Pattern.compile(
            "<a\\s[^>]*?href\\s*=\\s*[\"']([^\"'#]+)[\"'][^>]*>(.*?)</a>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final String BROWSER_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/124.0 Safari/537.36 StroyCheckBot/1.0";

    private final NewsSourceRepository sourceRepo;
    private final NewsArticleRepository articleRepo;
    private final ModerationItemRepository moderationRepo;
    private final ComplexRepository complexRepo;
    private final NewsAiParserService geminiService;

    private final AtomicBoolean running = new AtomicBoolean(false);

    @Value("${app.news.max-ai-per-run:10}")
    private int maxAiPerRun;

    @Value("${app.news.ai-delay-ms:4000}")
    private long aiDelayMs;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    public NewsIngestionService(
            NewsSourceRepository sourceRepo,
            NewsArticleRepository articleRepo,
            ModerationItemRepository moderationRepo,
            ComplexRepository complexRepo,
            NewsAiParserService geminiService) {
        this.sourceRepo = sourceRepo;
        this.articleRepo = articleRepo;
        this.moderationRepo = moderationRepo;
        this.complexRepo = complexRepo;
        this.geminiService = geminiService;
    }

    @Scheduled(cron = "${app.news.cron:0 0 8 * * *}")
    public void scheduledDailyFetch() {
        log.info("Запуск ежедневного сбора новостей...");
        runFetchAndParseCycle();
    }

    /** Вернуть в очередь статьи, упавшие из-за временных сбоев ИИ (старый формат ошибки). */
    private void requeueLegacyFailures() {
        for (NewsArticle a : articleRepo.findAllByProcessingStatusOrderByFetchedAtAsc("FAILED")) {
            String err = a.getProcessingError();
            if (err != null && err.startsWith("Ошибка ИИ-разбора новости")) {
                a.setProcessingStatus("NEW");
                articleRepo.save(a);
            }
        }
    }

    /** Ручной возврат всех упавших статей в очередь. */
    public int requeueAllFailed() {
        int n = 0;
        for (NewsArticle a : articleRepo.findAllByProcessingStatusOrderByFetchedAtAsc("FAILED")) {
            a.setProcessingStatus("NEW");
            a.setProcessingError(null);
            articleRepo.save(a);
            n++;
        }
        return n;
    }

    public Map<String, Object> runFetchAndParseCycle() {
        Map<String, Object> result = new LinkedHashMap<>();

        if (!running.compareAndSet(false, true)) {
            result.put("alreadyRunning", true);
            result.put("message", "Сбор уже выполняется, подождите завершения");
            return result;
        }

        try {
            return doCycle(result);
        } finally {
            running.set(false);
        }
    }

    private Map<String, Object> doCycle(Map<String, Object> result) {
        int fetchedCount = 0;
        int queuedCount = 0;
        int skippedCount = 0;
        int errorCount = 0;
        int aiTemporary = 0;
        int aiDeferred = 0;
        String aiProblem = null;

        requeueLegacyFailures();

        // ---------- 1. Забираем новости из источников ----------
        List<NewsSource> sources = sourceRepo.findAllByActiveTrueOrderByIdAsc();
        for (NewsSource source : sources) {
            if ("MANUAL".equalsIgnoreCase(source.getSourceType())) {
                continue; // ручной источник не опрашивается автоматически
            }
            try {
                List<FetchedItem> items = fetchFromSource(source);
                for (FetchedItem item : items) {
                    try {
                        String hash = sha256(normalize(item.title()) + "|" + normalize(item.link()) + "|" + normalize(item.text()));
                        if (articleRepo.existsByContentHash(hash)) {
                            continue;
                        }
                        NewsArticle article = new NewsArticle();
                        article.setSource(source);
                        article.setExternalUrl(item.link());
                        article.setContentHash(hash);
                        article.setTitle(item.title());
                        article.setRawText(cleanForDb(item.text()));
                        article.setFetchedAt(OffsetDateTime.now());
                        article.setProcessingStatus("NEW");
                        articleRepo.save(article);
                        fetchedCount++;
                    } catch (Exception itemEx) {
                        // дубликат или кривая запись — пропускаем её, остальные сохраняем
                        log.debug("Пропуск записи источника {}: {}", source.getName(), itemEx.getMessage());
                    }
                }
                source.setLastFetchedAt(OffsetDateTime.now());
                source.setLastError(null);
                sourceRepo.save(source);
            } catch (Exception ex) {
                errorCount++;
                source.setLastFetchedAt(OffsetDateTime.now());
                source.setLastError(describe(ex));
                sourceRepo.save(source);
                log.warn("Ошибка опроса источника id={} ({}): {}", source.getId(), source.getName(), describe(ex));
            }
        }

        // ---------- 2. Разбор ИИ ----------
        List<Complex> complexes = complexRepo.findAll();
        List<String> hints = complexes.stream()
                .limit(60)
                .map(c -> c.getName() + (c.getAddress() != null ? " (" + c.getAddress() + ")" : ""))
                .toList();

        boolean aiReady = geminiService.isConfigured();
        if (!aiReady) {
            aiProblem = "Не задана переменная GEMINI_API_KEY — разбор ИИ пропущен, статьи ждут в очереди";
        }

        List<NewsArticle> pendingArticles = articleRepo.findAllByProcessingStatusOrderByFetchedAtAsc("NEW");
        int aiCalls = 0;
        int transientStreak = 0;
        boolean aiStopped = !aiReady;

        for (NewsArticle article : pendingArticles) {
            String probe = (article.getTitle() == null ? "" : article.getTitle()) + " "
                    + (article.getRawText() == null ? "" : article.getRawText());

            // Дешёвый фильтр: явно не про стройку — не тратим запрос к ИИ
            if (!LOOKS_LIKE_CONSTRUCTION.matcher(probe).find()) {
                article.setProcessingStatus("SKIPPED");
                articleRepo.save(article);
                skippedCount++;
                continue;
            }

            if (aiStopped || aiCalls >= maxAiPerRun) {
                aiDeferred++; // останется NEW и обработается при следующем запуске
                continue;
            }

            if (aiCalls > 0) {
                sleep(aiDelayMs); // не упираемся в лимит запросов в минуту
            }
            aiCalls++;

            try {
                ParsedNewsDraft draft = geminiService.parseNewsArticle(article, hints);
                transientStreak = 0;

                if (!draft.relevantToConstruction()) {
                    article.setProcessingStatus("SKIPPED");
                    article.setProcessingError(null);
                    articleRepo.save(article);
                    skippedCount++;
                    continue;
                }

                Complex matched = matchComplex(complexes, draft.complexName(), draft.address(), article.getRawText());
                String sourceLabel = article.getExternalUrl() != null && !article.getExternalUrl().isBlank()
                        ? article.getExternalUrl()
                        : (article.getSource() != null ? article.getSource().getName() : "источник новостей");

                String reasonText = (draft.reasonText() != null && !draft.reasonText().isBlank())
                        ? draft.reasonText()
                        : draft.extractedFacts();

                ModerationItem mod = new ModerationItem();
                mod.setArticle(article);
                mod.setComplex(matched);
                mod.setProposedComplexName(draft.complexName());
                mod.setProposedAddress(draft.address());
                mod.setExtractedFacts(draft.extractedFacts());
                mod.setReasonText(reasonText);
                mod.setReasonWeight(draft.reasonWeight());
                mod.setReasonSource(sourceLabel);
                mod.setManagerQuestion(draft.managerQuestion());
                mod.setSuggestedInBlacklist(draft.suggestedInBlacklist());
                mod.setSuggestedPermitStatus(draft.suggestedPermitStatus());
                mod.setSuggestedGeoViolation(draft.suggestedGeoViolation());
                mod.setAiConfidence(draft.confidence());
                mod.setStatus("PENDING");
                mod.setCreatedAt(OffsetDateTime.now());
                moderationRepo.save(mod);

                article.setProcessingStatus("PARSED");
                article.setProcessingError(null);
                articleRepo.save(article);
                queuedCount++;

            } catch (TransientAiException ex) {
                // Сбой на стороне ИИ/настроек: статья остаётся NEW и будет разобрана в следующий раз
                aiTemporary++;
                aiProblem = ex.getMessage();
                article.setProcessingError(ex.getMessage());
                articleRepo.save(article);
                log.warn("ИИ временно недоступен: {}", ex.getMessage());
                transientStreak++;
                if (transientStreak >= 2) {
                    aiStopped = true; // лимит исчерпан — дальше не долбим
                }
            } catch (Exception ex) {
                errorCount++;
                article.setProcessingStatus("FAILED");
                article.setProcessingError(describe(ex));
                articleRepo.save(article);
                log.warn("Не удалось разобрать статью id={}: {}", article.getId(), describe(ex));
            }
        }

        result.put("sourcesChecked", sources.size());
        result.put("newArticlesFetched", fetchedCount);
        result.put("queuedForModeration", queuedCount);
        result.put("skippedNonRelevant", skippedCount);
        result.put("errors", errorCount);
        result.put("aiTemporaryFailures", aiTemporary);
        result.put("aiDeferred", aiDeferred);
        if (aiProblem != null) {
            result.put("aiProblem", aiProblem);
        }
        return result;
    }

    // ===================== Загрузка источников =====================

    private List<FetchedItem> fetchFromSource(NewsSource source) throws Exception {
        String url = source.getUrl() == null ? "" : source.getUrl().trim();
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            throw new IllegalArgumentException("Ссылка должна начинаться с http:// или https://");
        }

        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(25))
                .header("User-Agent", BROWSER_UA)
                .header("Accept", "application/rss+xml, application/atom+xml, application/xml;q=0.9, text/html;q=0.8, */*;q=0.5")
                .header("Accept-Language", "ru,en;q=0.8")
                .GET()
                .build();

        HttpResponse<byte[]> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofByteArray());
        int status = resp.statusCode();
        if (status < 200 || status >= 300) {
            String hint = (status == 403 || status == 429) ? " (сайт блокирует автоматические запросы)" : "";
            throw new IllegalStateException("HTTP " + status + hint);
        }

        byte[] bytes = resp.body();
        if (bytes == null || bytes.length == 0) {
            return List.of();
        }

        // Заголовок ASCII-безопасен: по нему понимаем, XML это или HTML
        String head = new String(bytes, 0, Math.min(bytes.length, 3000), StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
        boolean isXml = head.contains("<rss") || head.contains("<feed") || head.contains("<rdf:rdf")
                || (head.contains("<?xml") && head.contains("<item"));

        if (isXml) {
            // Парсим именно БАЙТЫ: так учитывается encoding из <?xml ... encoding="windows-1251"?>
            return parseXmlFeed(bytes);
        }

        String html = new String(bytes, detectCharset(resp, head));
        if ("WEB".equalsIgnoreCase(source.getSourceType())) {
            List<FetchedItem> links = extractArticleLinks(html, URI.create(url));
            if (!links.isEmpty()) {
                return links;
            }
        }

        String plain = stripHtml(html);
        if (plain.isBlank()) {
            return List.of();
        }
        String snippet = plain.length() > 4000 ? plain.substring(0, 4000) : plain;
        return List.of(new FetchedItem(source.getName(), url, snippet));
    }

    private static Charset detectCharset(HttpResponse<?> resp, String headLower) {
        try {
            String ct = resp.headers().firstValue("Content-Type").orElse("").toLowerCase(Locale.ROOT);
            Matcher m = Pattern.compile("charset=([\\w-]+)").matcher(ct);
            if (!m.find()) {
                m = Pattern.compile("charset=[\"']?([\\w-]+)").matcher(headLower);
            }
            if (m.find()) {
                return Charset.forName(m.group(1));
            }
        } catch (Exception ignored) {
            // неизвестная кодировка — берём UTF-8
        }
        return StandardCharsets.UTF_8;
    }

    /** Для источников типа WEB: достаём ссылки на статьи (заголовок + адрес) вместо «простыни» текста всей страницы. */
    private List<FetchedItem> extractArticleLinks(String html, URI base) {
        String baseHost = hostOf(base);
        Map<String, FetchedItem> found = new LinkedHashMap<>();

        Matcher m = ANCHOR.matcher(html);
        while (m.find() && found.size() < 30) {
            String text = stripHtml(m.group(2));
            if (text.length() < 35) continue; // слишком короткие — это меню и кнопки, а не заголовки

            try {
                URI abs = base.resolve(m.group(1).trim());
                String scheme = abs.getScheme();
                if (scheme == null || !(scheme.equals("http") || scheme.equals("https"))) continue;
                if (!baseHost.equals(hostOf(abs))) continue;

                String link = abs.toString();
                found.putIfAbsent(link, new FetchedItem(text, link, text));
            } catch (Exception ignored) {
                // битая ссылка — пропускаем
            }
        }
        return new ArrayList<>(found.values());
    }

    private static String hostOf(URI uri) {
        String h = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        return h.startsWith("www.") ? h.substring(4) : h;
    }

    private List<FetchedItem> parseXmlFeed(byte[] xml) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        // Защита от XXE, но без отказа от лент, у которых есть <!DOCTYPE>
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);

        var builder = factory.newDocumentBuilder();
        Document doc = builder.parse(new InputSource(new ByteArrayInputStream(xml)));

        List<FetchedItem> result = new ArrayList<>();
        NodeList items = doc.getElementsByTagName("item");
        if (items.getLength() == 0) {
            items = doc.getElementsByTagName("entry");
        }

        for (int i = 0; i < items.getLength(); i++) {
            Element el = (Element) items.item(i);
            String title = firstTagText(el, "title");
            String link = feedLink(el);
            String desc = firstTagText(el, "description");
            if (desc.isBlank()) desc = firstTagText(el, "summary");
            if (desc.isBlank()) desc = firstTagText(el, "content");
            if (desc.isBlank()) desc = firstTagText(el, "content:encoded");

            String cleanText = stripHtml(desc);
            if (cleanText.isBlank()) {
                cleanText = title;
            }
            if (!title.isBlank() || !cleanText.isBlank()) {
                result.add(new FetchedItem(title, link, cleanText));
            }
        }
        return result;
    }

    /** RSS: <link>url</link>. Atom: <link href="url"/> — раньше для Atom ссылка терялась. */
    private static String feedLink(Element item) {
        NodeList nl = item.getElementsByTagName("link");
        String fallback = "";
        for (int i = 0; i < nl.getLength(); i++) {
            Element l = (Element) nl.item(i);
            String text = l.getTextContent() == null ? "" : l.getTextContent().trim();
            if (!text.isEmpty()) return text;
            String href = l.getAttribute("href");
            if (href != null && !href.isBlank()) {
                String rel = l.getAttribute("rel");
                if (rel == null || rel.isBlank() || "alternate".equals(rel)) return href.trim();
                if (fallback.isEmpty()) fallback = href.trim();
            }
        }
        return fallback;
    }

    private static String firstTagText(Element parent, String tagName) {
        NodeList nl = parent.getElementsByTagName(tagName);
        if (nl.getLength() == 0) return "";
        String t = nl.item(0).getTextContent();
        return t == null ? "" : t.trim();
    }

    private static String stripHtml(String html) {
        if (html == null) return "";
        return html
                .replaceAll("(?is)<script.*?>.*?</script>", " ")
                .replaceAll("(?is)<style.*?>.*?</style>", " ")
                .replaceAll("<[^>]+>", " ")
                .replace("&nbsp;", " ")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&apos;", "'")
                .replace("&laquo;", "«")
                .replace("&raquo;", "»")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&amp;", "&")
                .replaceAll("\\s+", " ")
                .trim();
    }

    /** PostgreSQL не принимает символ NUL (\u0000) в text — это тоже ронял сохранение. */
    private static String cleanForDb(String s) {
        if (s == null) return "";
        return s.replace("\u0000", "");
    }

    private static Complex matchComplex(List<Complex> complexes, String name, String address, String rawText) {
        String n = normalize(name);
        String a = normalize(address);
        String body = normalize(rawText);

        // Минимальная длина защищает от ложных совпадений вроде «жк» или «юг»
        if (n.length() >= 4) {
            for (Complex c : complexes) {
                String cn = normalize(c.getName());
                if (cn.length() >= 4 && (cn.contains(n) || n.contains(cn))) {
                    return c;
                }
            }
        }
        if (a.length() >= 8) {
            for (Complex c : complexes) {
                String ca = normalize(c.getAddress());
                if (ca.length() >= 8 && (ca.contains(a) || a.contains(ca))) {
                    return c;
                }
            }
        }
        for (Complex c : complexes) {
            String cn = normalize(c.getName());
            if (cn.length() >= 8 && body.contains(cn)) {
                return c;
            }
        }
        return null;
    }

    private static String normalize(String s) {
        if (s == null) return "";
        return s.toLowerCase(Locale.ROOT)
                .replaceAll("[«»\"'.,!?()\\[\\]]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static String describe(Exception ex) {
        String m = ex.getMessage();
        String msg = (m == null || m.isBlank()) ? ex.getClass().getSimpleName() : m;
        return msg.length() > 500 ? msg.substring(0, 500) + "…" : msg;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
    }

    private static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private record FetchedItem(String title, String link, String text) {}
}
