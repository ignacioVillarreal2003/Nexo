package com.nexo.topic.domain.entity;

import com.nexo.topic.domain.entity.enums.CatalogStatus;
import com.nexo.topic.domain.entity.enums.SourceType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SourceTest {

    @Test
    void createStoresTheCollectionSettingsAndStartsActive() {
        Source source = Source.create("BBC Mundo", SourceType.RSS, "https://feeds.bbci.co.uk/mundo/rss.xml", 25, "es", null);

        assertThat(source.getMaxItems()).isEqualTo(25);
        assertThat(source.getLanguage()).isEqualTo("es");
        assertThat(source.getStatus()).isEqualTo(CatalogStatus.ACTIVE);
    }

    @Test
    void minimumPointsOnlyApplyToHackerNews() {
        Source hackerNews = Source.create("HN", SourceType.HACKERNEWS, "https://hn.algolia.com/api/v1/search", 15, null, 20);
        Source feed = Source.create("Feed", SourceType.RSS, "https://example.com/rss", 15, null, 20);

        assertThat(hackerNews.getMinPoints()).isEqualTo(20);
        assertThat(feed.getMinPoints()).isNull();
    }
}
