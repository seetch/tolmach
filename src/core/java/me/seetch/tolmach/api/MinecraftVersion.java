package me.seetch.tolmach.api;

import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Validated Minecraft version supporting both 1.21.x and 26.x release schemes.
 */
public record MinecraftVersion(int major, int minor, int patch, String preRelease, String canonical)
        implements Comparable<MinecraftVersion> {

    private static final Pattern STRICT_VERSION = Pattern.compile(
            "^(\\d{1,3})\\.(\\d{1,3})(?:\\.(\\d{1,3}))?(?:-((?:pre|rc|snapshot)(?:-?\\d{1,3})?))?$"
    );

    // Matches Paper/Bukkit platform version prefixes such as:
    // "26.1.2.build.45-stable", "26.4-rc-2.build.48-alpha", "1.21-R0.1-SNAPSHOT".
    private static final Pattern PLATFORM_PREFIX = Pattern.compile(
            "^(\\d{1,3}\\.\\d{1,3}(?:\\.\\d{1,3})?(?:-(?:pre|rc|snapshot)(?:-?\\d{1,3})?)?)(?:\\.build\\.\\d+(?:-[a-z0-9._-]+)?|-R\\d+\\.\\d+(?:-[A-Za-z0-9._-]+)?|$)"
    );

    public MinecraftVersion {
        if (major < 0 || minor < 0 || patch < 0) {
            throw new IllegalArgumentException("Version components must be non-negative");
        }
        Objects.requireNonNull(preRelease, "preRelease");
        Objects.requireNonNull(canonical, "canonical");
        if (!STRICT_VERSION.matcher(canonical).matches()) {
            throw new IllegalArgumentException("Invalid canonical Minecraft version: '" + canonical + "'");
        }
    }

    /**
     * Strictly parses a canonical Minecraft version string such as 1.21, 1.21.11, 26.1, 26.4.1, or 26.4-rc-2.
     */
    public static MinecraftVersion parse(String input) {
        Objects.requireNonNull(input, "version");
        Matcher matcher = STRICT_VERSION.matcher(input);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Invalid Minecraft version: '" + input + "'");
        }
        int major = Integer.parseInt(matcher.group(1));
        int minor = Integer.parseInt(matcher.group(2));
        int patch = matcher.group(3) != null ? Integer.parseInt(matcher.group(3)) : 0;
        String preRelease = matcher.group(4) != null ? matcher.group(4) : "";
        return new MinecraftVersion(major, minor, patch, preRelease, input);
    }

    /**
     * Parses a canonical version or Paper/Bukkit platform version string such as 26.1.2.build.45-stable.
     */
    public static MinecraftVersion parsePlatform(String input) {
        Objects.requireNonNull(input, "version");
        Matcher matcher = PLATFORM_PREFIX.matcher(input.trim());
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Cannot parse Minecraft version from platform string: '" + input + "'");
        }
        return parse(matcher.group(1));
    }

    public boolean isPreRelease() {
        return !preRelease.isEmpty();
    }

    @Override
    public int compareTo(MinecraftVersion other) {
        int cmp = Integer.compare(this.major, other.major);
        if (cmp != 0) {
            return cmp;
        }
        cmp = Integer.compare(this.minor, other.minor);
        if (cmp != 0) {
            return cmp;
        }
        cmp = Integer.compare(this.patch, other.patch);
        if (cmp != 0) {
            return cmp;
        }
        if (this.preRelease.isEmpty() && other.preRelease.isEmpty()) {
            return 0;
        }
        if (this.preRelease.isEmpty()) {
            return 1;
        }
        if (other.preRelease.isEmpty()) {
            return -1;
        }
        return this.preRelease.compareTo(other.preRelease);
    }

    @Override
    public String toString() {
        return canonical;
    }
}
