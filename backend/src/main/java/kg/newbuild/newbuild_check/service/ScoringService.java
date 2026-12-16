package kg.newbuild.newbuild_check.service;

import kg.newbuild.newbuild_check.dto.Reason;
import kg.newbuild.newbuild_check.dto.Report;
import kg.newbuild.newbuild_check.entity.Complex;
import kg.newbuild.newbuild_check.entity.Developer;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
public class ScoringService {

    public Report calculate(Complex c) {
        List<Reason> reasons = new ArrayList<>();
        Developer d = c.getDeveloper();
        String src = c.getSource();

        if (c.isInBlacklist()) {
            reasons.add(new Reason(
                    "Объект значится в списке незаконных строек Госстроя и мэрии", 50, src,
                    "Объект в списке незаконных строек. Что именно нарушено и можно ли его легализовать?"));
        }

        String permit = c.getPermitStatus() == null ? "" : c.getPermitStatus().trim();
        if ("Нет".equals(permit)) {
            reasons.add(new Reason(
                    "Разрешение на строительство отсутствует", 30, src,
                    "Покажите номер и дату разрешения на строительство. Можно его сфотографировать?"));
        } else if ("Нет данных".equals(permit)) {
            reasons.add(new Reason(
                    "Нет данных о разрешении на строительство", 10, src,
                    "Предоставьте разрешение на строительство и паспорт объекта в реестре Минстроя."));
        } else if (permit.startsWith("Да (")) {
            String note = permit.endsWith(")") && permit.length() > 5
                    ? permit.substring(4, permit.length() - 1).trim()
                    : permit.substring(4).trim();
            reasons.add(new Reason(
                    "Разрешение есть, но с оговорками: " + note, 15, src,
                    "Какие отклонения от проекта выявлены и устранены ли они?"));
        }

        String geo = c.getGeoViolation() == null ? "Нет" : c.getGeoViolation().trim();
        if (!geo.isEmpty() && !"Нет".equalsIgnoreCase(geo)) {
            String geoDetails = geo.replaceFirst("^Да\\s*\\(", "").replaceFirst("\\)$", "").trim();
            if (geoDetails.isEmpty()) {
                geoDetails = geo;
            }
            reasons.add(new Reason(
                    "Нарушение градостроительных норм: " + geoDetails,
                    15, src,
                    "Есть ли заключение о соответствии проекту и нормам по этажности и отступам?"));
        }

        if (d != null) {
            if (d.getFineProtocols() > 0) {
                reasons.add(new Reason(
                        "Застройщик в перечне неплательщиков штрафов мэрии: " + d.getFineProtocols()
                                + " протоколов, долг " + d.getDebtAmount().toBigInteger() + " сом",
                        30, d.getSourceNote(),
                        "Погашены ли штрафы и не грозит ли приостановка работ?"));
                if (d.getDebtAmount().compareTo(new BigDecimal("1000000")) > 0) {
                    reasons.add(new Reason("Долг по штрафам превышает 1 млн сом", 10, d.getSourceNote(),
                            "Как защищены деньги дольщиков: эскроу-счёт или банковская гарантия?"));
                }
            }
            if (d.getCourtCases() > 3) {
                reasons.add(new Reason("У застройщика много судебных дел: " + d.getCourtCases(), 20,
                        d.getSourceNote(), "Есть ли сейчас иски к компании и какие объекты они затрагивают?"));
            }
            if (d.getFrozenProjects() > 0) {
                reasons.add(new Reason("Ранее замораживал объекты: " + d.getFrozenProjects(), 25,
                        d.getSourceNote(), "Какие ваши объекты замораживались и когда их достроили?"));
            }
        }

        if (c.getIssueWeight() > 0 && c.getIssueText() != null) {
            reasons.add(new Reason(c.getIssueText(), c.getIssueWeight(), src,
                    "Как и когда будет решена эта проблема, и что прописано в договоре?"));
        }

        reasons.sort(Comparator.comparingInt(Reason::weight).reversed());

        int total = Math.min(100, reasons.stream().mapToInt(Reason::weight).sum());
        String level = total < 30 ? "LOW" : total < 60 ? "MEDIUM" : "HIGH";

        return new Report(c.getId(), c.getName(), d != null ? d.getName() : null,
                c.getAddress(), c.getRawFacts(), src, total, level, reasons, c.getAiSummary());
    }
}