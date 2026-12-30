package me.seetch.tolmach;

import me.seetch.tolmach.api.LanguageId;
import me.seetch.tolmach.api.MinecraftVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MinecraftVersionAndLanguageIdTest {

    @ParameterizedTest
    @CsvSource({
            "1.21, 1, 21, 0, 1.21",
            "1.21.11, 1, 21, 11, 1.21.11",
            "26.1, 26, 1, 0, 26.1",
            "26.1.2, 26, 1, 2, 26.1.2",
            "26.4.1, 26, 4, 1, 26.4.1"
    })
    void parsesCanonicalMinecraftVersions(String raw, int major, int minor, int patch, String expected) {
        MinecraftVersion version = MinecraftVersion.parse(raw);
        assertEquals(major, version.major());
        assertEquals(minor, version.minor());
        assertEquals(patch, version.patch());
        assertEquals(expected, version.canonical());
    }

    @ParameterizedTest
    @CsvSource({
            "26.1.2.build.45-stable, 26.1.2",
            "26.4.1.build.94-beta, 26.4.1",
            "26.4-rc-2.build.48-alpha, 26.4-rc-2",
            "1.21-R0.1-SNAPSHOT, 1.21",
            "1.21.11-R0.1-SNAPSHOT, 1.21.11",
            "1.21.11-rc1-R0.1-SNAPSHOT, 1.21.11-rc1",
            "26.1, 26.1"
    })
    void parsesPaperPlatformStringsIncluding26xBuildFormat(String platformString, String expectedCanonical) {
        // Reproduces bug #1: naive split("-")[0] turned "26.1.2.build.45-stable" into "26.1.2.build.45".
        MinecraftVersion parsed = MinecraftVersion.parsePlatform(platformString);
        assertEquals(expectedCanonical, parsed.canonical());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            " ",
            "../1.21",
            "1.21/../../etc/passwd",
            "1.21\\evil",
            "26.1.2.build.45-stable",
            "1.21?foo=bar",
            "1.21#frag",
            "abc",
            "1"
    })
    void rejectsInvalidOrUnsafeCanonicalVersions(String badVersion) {
        assertThrows(IllegalArgumentException.class, () -> MinecraftVersion.parse(badVersion));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "en_us",
            "RU_RU",
            "pt_br",
            "enws",
            "esan",
            "zlm_arab",
            "be_latn",
            "cbk_zam",
            "es_419",
            "tok"
    })
    void acceptsOfficialMinecraftLanguageCodes(String code) {
        LanguageId id = LanguageId.of(code);
        assertEquals(code.toLowerCase(Locale.ROOT), id.code());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            " ",
            "../en_us",
            "en/us",
            "en\\us",
            "ru_ru.json",
            "en-us",
            "ru_ru?a=1",
            "ru_ru%2f..",
            "a",
            "en_us "
    })
    void rejectsPathTraversalAndUnsafeLanguageCodes(String badCode) {
        // Reproduces bug #8: unvalidated language codes could escape cache dir or inject URL paths.
        assertThrows(IllegalArgumentException.class, () -> LanguageId.of(badCode));
    }

    @Test
    void convertsJavaLocaleToLanguageId() {
        assertEquals(LanguageId.of("ru_ru"), LanguageId.fromLocale(Locale.forLanguageTag("ru-RU")));
        assertEquals(LanguageId.EN_US, LanguageId.fromLocale(Locale.US));
        assertEquals(LanguageId.EN_US, LanguageId.fromLocale(Locale.ROOT));
    }

    @Test
    void comparesVersionsChronologically() {
        assertTrue(MinecraftVersion.parse("1.21").compareTo(MinecraftVersion.parse("1.21.11")) < 0);
        assertTrue(MinecraftVersion.parse("1.21.11").compareTo(MinecraftVersion.parse("26.1")) < 0);
        assertTrue(MinecraftVersion.parse("26.4-rc-2").compareTo(MinecraftVersion.parse("26.4")) < 0);
        assertTrue(MinecraftVersion.parse("26.4").compareTo(MinecraftVersion.parse("26.4.1")) < 0);
    }
}
