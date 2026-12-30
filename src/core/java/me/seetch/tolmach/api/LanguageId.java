package me.seetch.tolmach.api;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Validated Minecraft language identifier in lowercase form, such as en_us, ru_ru,
 * enws, or zlm_arab.
 */
public record LanguageId(String code) {

    // Matches all official Minecraft language codes (including enws and esan)
    // while rejecting path separators, dots, spaces, and URL metacharacters.
    private static final Pattern VALID_CODE = Pattern.compile("^[a-z]{2,8}(?:_[a-z0-9]{2,8}){0,3}$");

    public static final LanguageId EN_US = new LanguageId("en_us");

    public LanguageId {
        Objects.requireNonNull(code, "code");
        String normalized = code.toLowerCase(Locale.ROOT);
        if (!VALID_CODE.matcher(normalized).matches()) {
            throw new IllegalArgumentException("Invalid Minecraft language code: '" + code + "'");
        }
        code = normalized;
    }

    /**
     * Creates a validated LanguageId from a case-insensitive language code string.
     */
    public static LanguageId of(String code) {
        return new LanguageId(code);
    }

    /**
     * Converts a Java Locale to a Minecraft LanguageId, falling back to en_us when empty.
     */
    public static LanguageId fromLocale(Locale locale) {
        Objects.requireNonNull(locale, "locale");
        String language = locale.getLanguage().toLowerCase(Locale.ROOT);
        if (language.isEmpty()) {
            return EN_US;
        }
        String country = locale.getCountry().toLowerCase(Locale.ROOT);
        String candidate = country.isEmpty() ? language : language + "_" + country;
        if (!VALID_CODE.matcher(candidate).matches()) {
            return VALID_CODE.matcher(language).matches() ? new LanguageId(language) : EN_US;
        }
        return new LanguageId(candidate);
    }

    @Override
    public String toString() {
        return code;
    }
}
