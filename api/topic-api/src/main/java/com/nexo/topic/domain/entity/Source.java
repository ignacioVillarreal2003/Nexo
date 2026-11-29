package com.nexo.topic.domain.entity;

import com.nexo.topic.domain.entity.enums.CatalogStatus;
import com.nexo.topic.domain.entity.enums.SourceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "sources")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Source extends BaseEntity {

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 30)
    private SourceType type;

    @Column(name = "url", nullable = false, length = 1000)
    private String url;

    @Column(name = "max_items", nullable = false)
    private int maxItems;

    @Column(name = "language", length = 5)
    private String language;

    @Column(name = "min_points")
    private Integer minPoints;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private CatalogStatus status;

    public static Source create(String name, SourceType type, String url, int maxItems, String language,
                                Integer minPoints) {
        Source source = new Source();
        source.update(name, type, url, maxItems, language, minPoints);
        source.status = CatalogStatus.ACTIVE;
        return source;
    }

    public void update(String name, SourceType type, String url, int maxItems, String language, Integer minPoints) {
        this.name = name;
        this.type = type;
        this.url = url;
        this.maxItems = maxItems;
        this.language = language;
        this.minPoints = type == SourceType.HACKERNEWS ? minPoints : null;
    }

    public void changeStatus(CatalogStatus status) {
        this.status = status;
    }

    public boolean isActive() {
        return status == CatalogStatus.ACTIVE;
    }
}
