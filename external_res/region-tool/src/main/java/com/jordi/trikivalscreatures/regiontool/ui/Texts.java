package com.jordi.trikivalscreatures.regiontool.ui;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.MessageFormat;
import java.util.Locale;
import java.util.Properties;

/**
 * UI texts in Spanish and English ({@code lang/es.properties}, {@code lang/en.properties}, UTF-8).
 * A key missing from the chosen language falls back to English, then to the key itself.
 */
public final class Texts {

    public static final String[] LANGUAGES = {"es", "en"};
    private static Properties current = new Properties();
    private static Properties english = new Properties();
    private static String language = "es";

    private Texts() {
    }

    public static void load(String lang) {
        language = "en".equals(lang) ? "en" : "es";
        english = read("en");
        current = language.equals("en") ? english : read(language);
        Locale.setDefault(language.equals("en") ? Locale.ENGLISH : Locale.forLanguageTag("es-ES"));
    }

    public static String language() {
        return language;
    }

    private static Properties read(String lang) {
        Properties p = new Properties();
        try (InputStream in = Texts.class.getResourceAsStream("/lang/" + lang + ".properties")) {
            if (in != null) p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            System.err.println("Couldn't read texts for " + lang + ": " + e.getMessage());
        }
        return p;
    }

    /** The text for {@code key}, with {0}, {1}... filled from {@code args}. */
    public static String t(String key, Object... args) {
        String s = current.getProperty(key);
        if (s == null) s = english.getProperty(key, key);
        return args.length == 0 ? s : MessageFormat.format(s.replace("'", "''"), args);
    }
}
