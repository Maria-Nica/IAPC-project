package com.edupulse.retrievalpre.filter;

import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.filter.Filter;

import static org.assertj.core.api.Assertions.assertThat;

class LatestVersionFilterTest {

    @Test
    void defaultsToLatestWhenNoFilterIsGiven() {
        Filter.Expression expression = LatestVersionFilter.applyDefaultLatest(null);

        assertThat(expression.type()).isEqualTo(Filter.ExpressionType.EQ);
        assertThat(((Filter.Key) expression.left()).key()).isEqualTo("is_latest");
        assertThat(((Filter.Value) expression.right()).value()).isEqualTo("true");
    }

    @Test
    void andsLatestOntoFiltersThatDoNotMentionVersion() {
        Filter.Expression source = new Filter.Expression(
                Filter.ExpressionType.EQ, new Filter.Key("source"), new Filter.Value("a.pdf"));

        Filter.Expression expression = LatestVersionFilter.applyDefaultLatest(source);

        assertThat(expression.type()).isEqualTo(Filter.ExpressionType.AND);
        assertThat(expression.left()).isEqualTo(source);
        assertThat(((Filter.Key) ((Filter.Expression) expression.right()).left()).key()).isEqualTo("is_latest");
    }

    @Test
    void leavesExplicitVersionFiltersAlone() {
        Filter.Expression version = LatestVersionFilter.versionEquals(1);

        assertThat(LatestVersionFilter.applyDefaultLatest(version)).isSameAs(version);
        assertThat(LatestVersionFilter.mentionsVersionConstraint(version)).isTrue();
    }
}
