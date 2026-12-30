package me.seetch.tolmach;

import me.seetch.tolmach.api.LanguageId;
import me.seetch.tolmach.core.TolmachCore;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.KeybindComponent;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.TranslationArgument;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

import java.util.List;
import java.util.Optional;

/**
 * Renders Adventure Components to plain text while resolving TranslatableComponent nodes
 * against Tolmach's loaded translations for a target language.
 */
final class TolmachComponentRenderer {

    private TolmachComponentRenderer() {
    }

    static String renderPlain(Component component, TolmachCore core, LanguageId language) {
        if (component == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        appendComponent(component, core, language, out);
        return out.toString();
    }

    private static void appendComponent(
            Component component,
            TolmachCore core,
            LanguageId language,
            StringBuilder out
    ) {
        if (component instanceof TextComponent text) {
            out.append(text.content());
        } else if (component instanceof TranslatableComponent translatable) {
            Optional<String> found = core.findTranslation(language, translatable.key());
            String template = found.orElseGet(() ->
                    translatable.fallback() != null ? translatable.fallback() : translatable.key());

            List<TranslationArgument> args = translatable.arguments();
            if (args.isEmpty()) {
                out.append(template);
            } else {
                String[] renderedArgs = new String[args.size()];
                for (int i = 0; i < args.size(); i++) {
                    renderedArgs[i] = renderPlain(args.get(i).asComponent(), core, language);
                }
                out.append(formatTemplate(template, renderedArgs));
            }
        } else if (component instanceof KeybindComponent keybind) {
            out.append(keybind.keybind());
        } else {
            out.append(PlainTextComponentSerializer.plainText().serialize(component));
            return;
        }

        for (Component child : component.children()) {
            appendComponent(child, core, language, out);
        }
    }

    /**
     * Applies Minecraft-style %s, %1$s, and %% placeholders without throwing on malformed patterns.
     */
    static String formatTemplate(String template, String[] args) {
        if (template == null || args == null || args.length == 0 || template.indexOf('%') < 0) {
            return template == null ? "" : template;
        }

        StringBuilder out = new StringBuilder(template.length() + 16);
        int sequentialIndex = 0;
        int len = template.length();

        for (int i = 0; i < len; i++) {
            char c = template.charAt(i);
            if (c != '%' || i + 1 >= len) {
                out.append(c);
                continue;
            }
            char next = template.charAt(i + 1);
            if (next == '%') {
                out.append('%');
                i++;
            } else if (next == 's') {
                if (sequentialIndex < args.length) {
                    out.append(args[sequentialIndex++]);
                } else {
                    out.append("%s");
                }
                i++;
            } else if (next >= '1' && next <= '9') {
                int j = i + 1;
                while (j < len && template.charAt(j) >= '0' && template.charAt(j) <= '9') {
                    j++;
                }
                if (j + 1 < len && template.charAt(j) == '$' && template.charAt(j + 1) == 's') {
                    int pos = Integer.parseInt(template.substring(i + 1, j)) - 1;
                    if (pos >= 0 && pos < args.length) {
                        out.append(args[pos]);
                    } else {
                        out.append(template, i, j + 2);
                    }
                    i = j + 1;
                } else {
                    out.append(c);
                }
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
