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
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.*;

@Slf4j
@Service
public class NewsIngestionService {

    private final NewsSourceRepository sourceRepo;
    private final NewsArticleRepository articleRepo;
    private final ModerationItemRepository moderationRepo;
    private final ComplexRepository complexRepo;
    private final NewsAiParserService geminiService;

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

    @Transactional
    public Map<String, Object> runFetchAndParseCycle() {
        int fetchedCount = 0;
        int parsedPendingCount = 0;
        int skippedCount = 0;
        int errorCount = 0;

        List<NewsSource> sources = sourceRepo.findAllByActiveTrueOrderByIdAsc();
        for (NewsSource source : sources) {
            try {
                List<FetchedItem> items = fetchFromSource(source);
                for (FetchedItem item : items) {
                    String hash = sha256(normalize(item.title()) + "|" + normalize(item.link()) + "|" + normalize(item.text()));
                    if (articleRepo.existsByContentHash(hash)) {
                        continue;
                    }

                    NewsArticle article = new NewsArticle();
                    article.setSource(source);
                    article.setExternalUrl(item.link());
                    article.setContentHash(hash);
                    article.setTitle(item.title());
                    article.setRawText(item.text());
                    article.setFetchedAt(OffsetDateTime.now());
                    article.setProcessingStatus("NEW");
                    article = articleRepo.save(article);
                    fetchedCount++;
                }

                source.setLastFetchedAt(OffsetDateTime.now());
                source.setLastError(null);
                sourceRepo.save(source);
            } catch (Exception ex) {
                errorCount++;
                source.setLastFetchedAt(OffsetDateTime.now());
                source.setLastError(ex.getMessage());
                sourceRepo.save(source);
                log.warn("Ошибка опроса источника id={} ({}): {}", source.getId(), source.getName(), ex.getMessage());
            }
        }

        List<Complex> complexes = complexRepo.findAll();
        List<String> hints = complexes.stream()
                .limit(60)
                .map(c -> c.getName() + (c.getAddress() != null ? " (" + c.getAddress() + ")" : ""))
                .toList();

        List<NewsArticle> pendingArticles = articleRepo.findAllByProcessingStatusOrderByFetchedAtAsc("NEW");
        for (NewsArticle article : pendingArticles) {
            try {
                ParsedNewsDraft draft = geminiService.parseNewsArticle(article, hints);
                if (!draft.relevantToConstruction()) {
                    article.setProcessingStatus("SKIPPED");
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
                parsedPendingCount++;
            } catch (Exception ex) {
                errorCount++;
                article.setProcessingStatus("FAILED");
                article.setProcessingError(ex.getMessage());
                articleRepo.save(article);
            }
        }

        return Map.of(
                "sourcesChecked", sources.size(),
                "newArticlesFetched", fetchedCount,
                "queuedForModeration", parsedPendingCount,
                "skippedNonRelevant", skippedCount,
                "errors", errorCount
        );
    }

    private List<FetchedItem> fetchFromSource(NewsSource source) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(source.getUrl()))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", "StroyCheckBot/1.0")
                .GET()
                .build();

        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("HTTP " + resp.statusCode());
        }

        String body = resp.body();
        if (body == null || body.isBlank()) {
            return List.of();
        }

        String trimmed = body.trim();
        if (trimmed.startsWith("<?xml") || trimmed.contains("<rss") || trimmed.contains("<feed")) {
            return parseXmlFeed(trimmed);
        }

        String plain = stripHtml(trimmed);
        if (plain.isBlank()) {
            return List.of();
        }
        String snippet = plain.length() > 4000 ? plain.substring(0, 4000) : plain;
        return List.of(new FetchedItem(source.getName(), source.getUrl(), snippet));
    }

    private List<FetchedItem> parseXmlFeed(String xml) throws Exception {
        var factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var builder = factory.newDocumentBuilder();
        Document doc = builder.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));

        List<FetchedItem> result = new ArrayList<>();
        NodeList items = doc.getElementsByTagName("item");
        if (items.getLength() == 0) {
            items = doc.getElementsByTagName("entry");
        }

        for (int i = 0; i < items.getLength(); i++) {
            Element el = (Element) items.item(i);
            String title = firstTagText(el, "title");
            String link = firstTagText(el, "link");
            String desc = firstTagText(el, "description");
            if (desc.isBlank()) {
                desc = firstTagText(el, "summary");
            }
            if (desc.isBlank()) {
                desc = firstTagText(el, "content");
            }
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
                .replace("&quot;", "\"")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static Complex matchComplex(List<Complex> complexes, String name, String address, String rawText) {
        String n = normalize(name);
        String a = normalize(address);
        String body = normalize(rawText);

        if (!n.isEmpty()) {
            for (Complex c : complexes) {
                String cn = normalize(c.getName());
                if (!cn.isEmpty() && (cn.contains(n) || n.contains(cn))) {
                    return c;
                }
            }
        }
        if (!a.isEmpty()) {
            for (Complex c : complexes) {
                String ca = normalize(c.getAddress());
                if (!ca.isEmpty() && (ca.contains(a) || a.contains(ca))) {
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