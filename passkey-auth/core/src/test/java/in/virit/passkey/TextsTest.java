package in.virit.passkey;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Properties;
import java.util.TreeSet;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** The translations are whole, and chosen by language. */
class TextsTest {

    @ParameterizedTest
    @ValueSource(strings = {"da", "de", "es", "fi", "fr", "is", "it", "nl", "no", "pl", "pt", "sv"})
    void eachLanguageHasTheSameTextsWithTheSamePlaces(String language) throws Exception {
        Properties english = load("messages.properties");
        Properties other = load("messages_" + language + ".properties");
        assertEquals(new TreeSet<>(english.stringPropertyNames()), new TreeSet<>(other.stringPropertyNames()));
        for (String key : english.stringPropertyNames()) {
            assertFalse(other.getProperty(key).isBlank(), key);
            assertEquals(places(english.getProperty(key)), places(other.getProperty(key)), key);
        }
    }

    @Test
    void theLanguageIsFoundWithAndWithoutARegion() {
        assertEquals("Kirjaudu", Texts.text(Locale.forLanguageTag("fi-FI"), "sign-in.button"));
        assertEquals("Anmelden", Texts.text(Locale.forLanguageTag("de-AT"), "sign-in.button"));
        for (String norwegian : new String[]{"nb-NO", "nn", "no"}) {
            assertEquals("Logg inn", Texts.text(Locale.forLanguageTag(norwegian), "sign-in.button"));
        }
        assertEquals("Sign in", Texts.text(Locale.JAPANESE, "sign-in.button"), "English when there is none");
    }

    @Test
    void valuesAreFilledInAsTheyAre() {
        assertEquals("Edit {1} o'hara", Texts.text(Locale.ENGLISH, "users.edit", "{1} o'hara"));
    }

    private static TreeSet<String> places(String text) {
        var places = new TreeSet<String>();
        Pattern.compile("\\{\\d}").matcher(text).results().forEach(r -> places.add(r.group()));
        return places;
    }

    private static Properties load(String file) throws Exception {
        var texts = new Properties();
        try (var reader = new InputStreamReader(Texts.class.getResourceAsStream(file), StandardCharsets.UTF_8)) {
            texts.load(reader);
        }
        return texts;
    }
}
