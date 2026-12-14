package io.github.danielreker.smartquizzes.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;


public final class StatisticsUtils {

    private StatisticsUtils() {
    }

    public static Optional<BigDecimal> average(
            Collection<BigDecimal> values,
            int scale
    ) {
        if (values.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(values
                .stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(values.size()), scale, RoundingMode.HALF_UP));
    }

    public static Optional<BigDecimal> median(
            Collection<BigDecimal> values,
            int scale
    ) {
        if (values.isEmpty()) {
            return Optional.empty();
        }

        final List<BigDecimal> sorted = values
                .stream()
                .sorted()
                .toList();

        final int middle = sorted.size() / 2;

        if (sorted.size() % 2 == 1) {
            return Optional.of(sorted.get(middle));
        }

        return Optional.of(sorted
                .get(middle - 1)
                .add(sorted.get(middle))
                .divide(BigDecimal.valueOf(2), scale, RoundingMode.HALF_UP));
    }

    public static Optional<BigDecimal> percent(
            BigDecimal value,
            BigDecimal total,
            int scale
    ) {
        if (total.compareTo(BigDecimal.ZERO) == 0) {
            return Optional.empty();
        }

        return Optional.of(value
                .multiply(BigDecimal.valueOf(100))
                .divide(total, scale, RoundingMode.HALF_UP));
    }

    public static <T> Optional<BigDecimal> matchedPercent(
            Collection<T> values,
            Predicate<? super T> predicate,
            int scale
    ) {
        if (values.isEmpty()) {
            return Optional.empty();
        }

        final long matchedCount = values
                .stream()
                .filter(predicate)
                .count();

        return percent(BigDecimal.valueOf(matchedCount), BigDecimal.valueOf(values.size()), scale);
    }

}
