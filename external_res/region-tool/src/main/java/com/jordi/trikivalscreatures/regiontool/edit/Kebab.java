package com.jordi.trikivalscreatures.regiontool.edit;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Ids from names (design: the pop-up's id rules, decision 18): accents become the plain letter, everything lower
 * case, every character that isn't a letter or digit becomes '-', repeated '-' merged, '-' trimmed at both ends.
 * "Nido  de Pejelagartos!" -> "nido-de-pejelagartos", "Regi\u00f3n" -> "region", "Pe\u00f1a" -> "pena".
 */
public final class Kebab {

    private Kebab() {
    }

    public static String of(String text) {
        if (text == null) return "";
        StringBuilder b = new StringBuilder();
        for (char c : plain(text).toCharArray()) {
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) b.append(c);
            else if (b.length() > 0 && b.charAt(b.length() - 1) != '-') b.append('-');
        }
        int end = b.length();
        while (end > 0 && b.charAt(end - 1) == '-') end--;
        return b.substring(0, end);
    }

    /** One typed character for the id field: a lower-case letter or digit, or '-' for anything else. */
    public static char idChar(char c) {
        String p = plain(String.valueOf(c));
        char x = p.isEmpty() ? '-' : p.charAt(0);
        return (x >= 'a' && x <= 'z') || (x >= '0' && x <= '9') ? x : '-';
    }

    private static String plain(String s) {
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.replace('\u00df', 's').replace('\u00e6', 'a').replace('\u0153', 'o').toLowerCase(Locale.ROOT);
    }
}
