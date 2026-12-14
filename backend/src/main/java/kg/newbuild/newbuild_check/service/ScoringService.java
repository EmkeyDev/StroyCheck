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

        if (!c.isHasPermit()) {
            reasons.add(new Reason(
                    "Нет разрешения на строительство", 40, c.getPermitSource(),
                    "Покажите номер и дату разрешения на строительство. Можно его сфотографировать?"));
        }
        if ("под снос".equals(c.getStatus())) {
            reasons.add(new Reason(
                    "Объект включён в список на снос", 40, "Список сносов (тест)",
                    "Почему объект попал в список на снос и что с ним будет с моими деньгами?"));
        }
        if ("заморожен".equals(c.getStatus())) {
            reasons.add(new Reason(
                    "Строительство этого объекта заморожено", 25, "Новости (тест)",
                    "Когда возобновится стройка и что прописано в договоре на случай срыва сроков?"));
        }
        if (d != null) {
            if (d.getCourtCases() > 3) {
                reasons.add(new Reason(
                        "У застройщика много судебных дел: " + d.getCourtCases(), 20, "База судов (тест)",
                        "Есть ли сейчас иски к компании и какие объекты они затрагивают?"));
            }
            if (d.getFrozenProjects() > 0) {
                reasons.add(new Reason(
                        "Ранее замораживал объекты: " + d.getFrozenProjects(), 25, d.getSourceNote(),
                        "Какие ваши объекты замораживались, почему и когда их достроили?"));
            }
            if (d.getDebtAmount() != null && d.getDebtAmount().compareTo(new BigDecimal("1000000")) > 0) {
                reasons.add(new Reason(
                        "Долги застройщика: " + d.getDebtAmount().toBigInteger() + " сом", 15, d.getSourceNote(),
                        "Как защищены деньги дольщиков: есть ли эскроу-счёт или банковская гарантия?"));
            }
        }

        reasons.sort(Comparator.comparingInt(Reason::weight).reversed());

        int total = Math.min(100, reasons.stream().mapToInt(Reason::weight).sum());
        String level = total < 30 ? "LOW" : total < 70 ? "MEDIUM" : "HIGH";

        return new Report(c.getId(), c.getName(), d != null ? d.getName() : null, total, level, reasons);
    }
}