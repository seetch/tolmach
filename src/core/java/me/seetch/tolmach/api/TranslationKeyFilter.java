package me.seetch.tolmach.api;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Predicate selecting which translation keys are retained in memory when parsing a language file.
 */
@FunctionalInterface
public interface TranslationKeyFilter {

    List<String> DEFAULT_PREFIXES = List.of(
            "block.",
            "item.",
            "effect.",
            "enchantment.",
            "entity."
    );

    boolean test(String key);

    /**
     * Retains keys for blocks, items, effects, enchantments, and entities across all namespaces.
     */
    static TranslationKeyFilter defaultPrefixes() {
        return prefixes(DEFAULT_PREFIXES);
    }

    /**
     * Retains keys starting with any of the supplied prefixes.
     *
     * @param prefixes non-empty collection of key prefixes
     * @return prefix-based filter
     */
    static TranslationKeyFilter prefixes(Collection<String> prefixes) {
        Objects.requireNonNull(prefixes, "prefixes");
        String[] array = prefixes.stream()
                .filter(Objects::nonNull)
                .filter(s -> !s.isEmpty())
                .distinct()
                .toArray(String[]::new);
        if (array.length == 0) {
            return allowAll();
        }
        return key -> {
            for (String prefix : array) {
                if (key.startsWith(prefix)) {
                    return true;
                }
            }
            return false;
        };
    }

    /**
     * Retains every key from the language file.
     */
    static TranslationKeyFilter allowAll() {
        return key -> true;
    }
}
