package com.typeahead;

import com.typeahead.util.QueryNormalizer;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TypeaheadApplicationTests {
    @Test
    void normalizesQueriesForPrefixMatching() {
        assertThat(QueryNormalizer.normalize("  iPhone_15 Pro!!  ")).isEqualTo("iphone 15 pro");
    }
}