package com.edupulse.retrievalpre.filter;

import org.springframework.ai.vectorstore.filter.Filter;

/**
 * Default retrieval only sees the newest edition of each document ({@code is_latest = "true"}).
 * An explicit {@code version} or {@code is_latest} in the user filter turns that default off.
 */
public final class LatestVersionFilter {

    private LatestVersionFilter() {
    }

    public static Filter.Expression latestOnly() {
        return new Filter.Expression(
                Filter.ExpressionType.EQ,
                new Filter.Key("is_latest"),
                new Filter.Value("true"));
    }

    public static Filter.Expression versionEquals(int version) {
        return new Filter.Expression(
                Filter.ExpressionType.EQ,
                new Filter.Key("version"),
                new Filter.Value(version));
    }

    /**
     * @param userFilter validated filter from the URL, or {@code null} when none was given
     * @return filter that prefers the latest version unless the user already constrained versioning
     */
    public static Filter.Expression applyDefaultLatest(Filter.Expression userFilter) {
        if (userFilter == null) {
            return latestOnly();
        }
        if (mentionsVersionConstraint(userFilter)) {
            return userFilter;
        }
        return new Filter.Expression(Filter.ExpressionType.AND, userFilter, latestOnly());
    }

    static boolean mentionsVersionConstraint(Filter.Operand operand) {
        if (!(operand instanceof Filter.Expression expression)) {
            return false;
        }
        return switch (expression.type()) {
            case AND, OR -> mentionsVersionConstraint(expression.left())
                    || mentionsVersionConstraint(expression.right());
            default -> expression.left() instanceof Filter.Key key
                    && ("version".equals(key.key()) || "is_latest".equals(key.key()));
        };
    }
}
