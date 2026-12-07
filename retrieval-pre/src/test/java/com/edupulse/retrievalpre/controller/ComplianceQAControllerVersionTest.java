package com.edupulse.retrievalpre.controller;

import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.filter.Filter;

import static org.assertj.core.api.Assertions.assertThat;

class ComplianceQAControllerVersionTest {

    @Test
    void withoutVersionParamDefaultsToLatestOnly() {
        Filter.Expression expression = ComplianceQAController.resolveVersionFilter(null, null);

        assertThat(expression.type()).isEqualTo(Filter.ExpressionType.EQ);
        assertThat(((Filter.Key) expression.left()).key()).isEqualTo("is_latest");
        assertThat(((Filter.Value) expression.right()).value()).isEqualTo("true");
    }

    @Test
    void versionParamSelectsThatEditionExplicitly() {
        Filter.Expression expression = ComplianceQAController.resolveVersionFilter(null, 1);

        assertThat(expression.type()).isEqualTo(Filter.ExpressionType.EQ);
        assertThat(((Filter.Key) expression.left()).key()).isEqualTo("version");
        assertThat(((Filter.Value) expression.right()).value()).isEqualTo(1);
    }

    @Test
    void versionParamCombinesWithAnExistingFilter() {
        Filter.Expression source = new Filter.Expression(
                Filter.ExpressionType.EQ, new Filter.Key("doc_id"), new Filter.Value("owasp-top10"));

        Filter.Expression expression = ComplianceQAController.resolveVersionFilter(source, 2);

        assertThat(expression.type()).isEqualTo(Filter.ExpressionType.AND);
        assertThat(expression.left()).isEqualTo(source);
        Filter.Expression version = (Filter.Expression) expression.right();
        assertThat(((Filter.Key) version.left()).key()).isEqualTo("version");
        assertThat(((Filter.Value) version.right()).value()).isEqualTo(2);
    }
}
