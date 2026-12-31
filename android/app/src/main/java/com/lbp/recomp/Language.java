package com.lbp.recomp;

import java.util.Locale;

/** The PS3's languages that the game has. No Android classes, so SettingsTest runs on a PC. */
enum Language {
    ENGLISH(1, "en", "English"), FRENCH(2, "fr", "Français"), SPANISH(3, "es", "Español"), GERMAN(4, "de", "Deutsch"),
    ITALIAN(5, "it", "Italiano"), DUTCH(6, "nl", "Nederlands"), PORTUGUESE(7, "pt", "Português"), RUSSIAN(8, "ru", "Русский"),
    FINNISH(12, "fi", "Suomi"), SWEDISH(13, "sv", "Svenska"), DANISH(14, "da", "Dansk"), NORWEGIAN(15, "no", "Norsk"),
    POLISH(16, "pl", "Polski"), JAPANESE(0, "ja", "日本語"), KOREAN(9, "ko", "한국어"), CHINESE(10, "zh", "中文");

    /** CELL_SYSUTIL_LANG_... */
    final int id;
    final String code, name;

    Language(int id, String code, String name) { this.id = id; this.code = code; this.name = name; }

    /** The number for the game: the chosen one, or the device's language, or English if the game does not have it. */
    static int of(int chosen, Locale device) {
        if (chosen >= 0) return chosen;
        String code = device.getLanguage().replaceFirst("^n[bn]$", "no");      // Norwegian has two of its own
        for (Language l : values()) if (l.code.equals(code)) return l.id;
        return ENGLISH.id;
    }
}
