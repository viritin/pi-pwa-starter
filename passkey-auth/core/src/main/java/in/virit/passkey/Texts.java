package in.virit.passkey;

import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.internal.LocaleUtil;
import com.vaadin.flow.server.VaadinRequest;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The library's texts in the visitor's language, from {@code messages_xx.properties}
 * next to this class, and over them the application's own
 * {@code passkey-auth_xx.properties}, if it has any.
 * <p>
 * The language is the application's when it has one: that of its UI, if it has
 * translations of its own or has set the locale. An application that has done
 * neither leaves the UI in the language of the server, which says nothing of the
 * visitor, so then the browser is asked. {@code passkey.language} fixes it.
 */
final class Texts {

    /** The value of {@code passkey.language} for using the UI's locale whatever it is. */
    static final String LANGUAGE_OF_UI = "ui";

    private static final Map<String, Map<String, String>> BY_LANGUAGE = new ConcurrentHashMap<>();

    private Texts() {
    }

    /** What is known of the language when a UI is opened. */
    private record Choice(String configured, Locale browser) {
    }

    /** Notes what the browser asks for; only the request that opens the UI tells it. */
    static void init(UI ui, String configured) {
        VaadinRequest request = VaadinRequest.getCurrent();
        List<Locale> wanted = request == null ? List.of() : Collections.list(request.getLocales());
        Locale browser = wanted.stream().filter(locale -> isTranslated(language(locale))).findFirst().orElse(null);
        ComponentUtil.setData(ui, Choice.class, new Choice(configured, browser));
    }

    static Locale locale() {
        UI ui = UI.getCurrent();
        if (ui == null) {
            return Locale.ENGLISH;
        }
        Choice choice = ComponentUtil.getData(ui, Choice.class);
        if (choice == null) {
            return ui.getLocale();
        }
        if (choice.configured() != null && !choice.configured().equals(LANGUAGE_OF_UI)) {
            return Locale.forLanguageTag(choice.configured());
        }
        boolean chosenByApplication = LANGUAGE_OF_UI.equals(choice.configured())
                || !ui.getLocale().equals(Locale.getDefault())
                || LocaleUtil.getI18NProvider().map(p -> !p.getProvidedLocales().isEmpty()).orElse(false);
        if (chosenByApplication) {
            return ui.getLocale();
        }
        return choice.browser() == null ? Locale.ENGLISH : choice.browser();
    }

    /** The text in the current visitor's language, with {@code {0}}, {@code {1}}… replaced. */
    static String text(String key, Object... values) {
        return text(locale(), key, values);
    }

    static String text(Locale locale, String key, Object... values) {
        String text = texts(language(locale)).getOrDefault(key, key);
        for (int i = 0; i < values.length; i++) {
            text = text.replace("{" + i + "}", String.valueOf(values[i]));
        }
        return text;
    }

    static String date(Instant instant) {
        return format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG), instant);
    }

    static String dateAndTime(Instant instant) {
        return format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT), instant);
    }

    private static String format(DateTimeFormatter formatter, Instant instant) {
        return formatter.withLocale(locale()).format(instant.atZone(ZoneId.systemDefault()));
    }

    /** The language of the texts: both written forms of Norwegian get the one there is. */
    private static String language(Locale locale) {
        return switch (locale.getLanguage()) {
            case "nb", "nn" -> "no";
            case String other -> other;
        };
    }

    private static boolean isTranslated(String language) {
        return language.equals("en") || !own(language).isEmpty() || !applications(language).isEmpty();
    }

    /** All the texts for a language, in English where it has none. */
    private static Map<String, String> texts(String language) {
        return BY_LANGUAGE.computeIfAbsent(language, l -> {
            Properties all = new Properties();
            all.putAll(own(""));
            all.putAll(applications(""));
            all.putAll(own(l));
            all.putAll(applications(l));
            return Map.copyOf(all.stringPropertyNames().stream()
                    .collect(java.util.stream.Collectors.toMap(key -> key, all::getProperty)));
        });
    }

    private static Properties own(String language) {
        return read(Texts.class.getResourceAsStream(file("messages", language)));
    }

    private static Properties applications(String language) {
        ClassLoader application = Thread.currentThread().getContextClassLoader();
        return application == null ? new Properties()
                : read(application.getResourceAsStream(file("passkey-auth", language)));
    }

    private static String file(String name, String language) {
        return name + (language.isEmpty() ? "" : "_" + language) + ".properties";
    }

    private static Properties read(InputStream file) {
        Properties texts = new Properties();
        if (file != null) {
            try (var reader = new InputStreamReader(file, StandardCharsets.UTF_8)) {
                texts.load(reader);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return texts;
    }
}
