/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.helpers;

import com.th3nekit.finegram.core.configs.FinegramAppearanceConfig;

import org.telegram.messenger.LocaleController;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public final class PhoneCountryHelper {

    private static final LinkedHashMap<String, Country> PREFIXES = new LinkedHashMap<>();

    static {
        put("888", "🌐");
        put("380", "🇺🇦", "UA");
        put("375", "🇧🇾", "BY");
        put("374", "🇦🇲", "AM");
        put("373", "🇲🇩", "MD");
        put("372", "🇪🇪", "EE");
        put("371", "🇱🇻", "LV");
        put("370", "🇱🇹", "LT");
        put("998", "🇺🇿", "UZ");
        put("996", "🇰🇬", "KG");
        put("995", "🇬🇪", "GE");
        put("994", "🇦🇿", "AZ");
        put("993", "🇹🇲", "TM");
        put("992", "🇹🇯", "TJ");
        put("972", "🇮🇱", "IL");
        put("971", "🇦🇪", "AE");
        put("966", "🇸🇦", "SA");
        put("886", "🇹🇼", "TW");
        put("358", "🇫🇮", "FI");
        put("351", "🇵🇹", "PT");
        put("420", "🇨🇿", "CZ");
        put("421", "🇸🇰", "SK");
        put("359", "🇧🇬", "BG");
        put("381", "🇷🇸", "RS");
        put("385", "🇭🇷", "HR");
        put("77", "🇰🇿", "KZ");
        put("76", "🇰🇿", "KZ");
        put("90", "🇹🇷", "TR");
        put("86", "🇨🇳", "CN");
        put("84", "🇻🇳", "VN");
        put("82", "🇰🇷", "KR");
        put("81", "🇯🇵", "JP");
        put("66", "🇹🇭", "TH");
        put("65", "🇸🇬", "SG");
        put("62", "🇮🇩", "ID");
        put("61", "🇦🇺", "AU");
        put("55", "🇧🇷", "BR");
        put("54", "🇦🇷", "AR");
        put("52", "🇲🇽", "MX");
        put("49", "🇩🇪", "DE");
        put("48", "🇵🇱", "PL");
        put("46", "🇸🇪", "SE");
        put("47", "🇳🇴", "NO");
        put("45", "🇩🇰", "DK");
        put("44", "🇬🇧", "GB");
        put("43", "🇦🇹", "AT");
        put("41", "🇨🇭", "CH");
        put("40", "🇷🇴", "RO");
        put("39", "🇮🇹", "IT");
        put("36", "🇭🇺", "HU");
        put("34", "🇪🇸", "ES");
        put("33", "🇫🇷", "FR");
        put("32", "🇧🇪", "BE");
        put("31", "🇳🇱", "NL");
        put("30", "🇬🇷", "GR");
        put("20", "🇪🇬", "EG");
        put("91", "🇮🇳", "IN");
        put("7", "🇷🇺", "RU");
        put("1", "🇺🇸/🇨🇦", "US", "CA");
    }

    private static final class Country {
        final String flag;
        final String[] codes;

        Country(String flag, String[] codes) {
            this.flag = flag;
            this.codes = codes;
        }

        String label() {
            if (codes.length == 0) {
                return flag + " Anonymous";
            }
            Locale locale = LocaleController.getInstance().getCurrentLocale();
            if (locale == null) {
                locale = Locale.getDefault();
            }
            StringBuilder label = new StringBuilder(flag);
            for (int i = 0; i < codes.length; i++) {
                label.append(i == 0 ? " " : " / ").append(new Locale("", codes[i]).getDisplayCountry(locale));
            }
            return label.toString();
        }
    }

    private static void put(String prefix, String flag, String... codes) {
        PREFIXES.put(prefix, new Country(flag, codes));
    }

    private PhoneCountryHelper() {
    }

    public static String describe(String rawPhone) {
        Country country = find(rawPhone);
        return country == null ? null : country.label();
    }

    public static String flag(String rawPhone) {
        Country country = find(rawPhone);
        return country == null ? null : country.flag;
    }

    private static Country find(String rawPhone) {
        if (rawPhone == null || rawPhone.isEmpty() || !FinegramAppearanceConfig.INSTANCE.getPhoneCountry()) {
            return null;
        }
        StringBuilder digits = new StringBuilder(rawPhone.length());
        for (int i = 0; i < rawPhone.length(); i++) {
            char c = rawPhone.charAt(i);
            if (c >= '0' && c <= '9') {
                digits.append(c);
            }
        }
        if (digits.length() < 4) {
            return null;
        }
        String norm = digits.toString();
        for (Map.Entry<String, Country> e : PREFIXES.entrySet()) {
            if (norm.startsWith(e.getKey())) {
                return e.getValue();
            }
        }
        return null;
    }
}
