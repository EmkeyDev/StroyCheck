package kg.newbuild.newbuild_check.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "complexes")
@Getter
@Setter
public class Complex {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "developer_id")
    private Developer developer;

    private Double lat;
    private Double lon;

    @Column(name = "has_permit")
    private boolean hasPermit;

    @Column(name = "permit_source")
    private String permitSource;

    private String status;
}