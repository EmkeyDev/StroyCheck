package kg.newbuild.newbuild_check.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "developers")
@Getter
@Setter
public class Developer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    @Column(name = "court_cases")
    private int courtCases;

    @Column(name = "debt_amount")
    private BigDecimal debtAmount;

    @Column(name = "frozen_projects")
    private int frozenProjects;

    @Column(name = "fine_protocols")
    private int fineProtocols;

    @Column(name = "source_note")
    private String sourceNote;
}
