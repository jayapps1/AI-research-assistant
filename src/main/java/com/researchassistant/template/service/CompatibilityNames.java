package com.researchassistant.template.service;

import java.text.Normalizer;
import java.util.*;

/** Explicit aliases only: no fuzzy match can establish institutional authority. */
public final class CompatibilityNames {
    private static final Properties ALIASES = new Properties();
    static {
        try (var input = CompatibilityNames.class.getResourceAsStream("/template-compatibility-aliases.properties")) {
            if(input != null) ALIASES.load(input);
        } catch(java.io.IOException ex) { throw new ExceptionInInitializerError(ex); }
    }
    private CompatibilityNames() {}
    public static String normalized(String value) {
        return Normalizer.normalize(Objects.toString(value,""),Normalizer.Form.NFKC)
            .toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+"," ").trim();
    }
    public static String canonical(String category,String value) {
        String key=normalized(value);
        return normalized(ALIASES.getProperty(normalized(category)+"."+key.replace(' ','_'),key));
    }
}
