package org.jeecg.modules.business.domain.api.shouman;

import lombok.Getter;

@Getter
public enum ZodiacSign {

    ARIES("白羊座", "Aries", "Bélier", "Widder", "Ariete", "Aries"),
    TAURUS("金牛座", "Taurus", "Taureau", "Stier", "Toro", "Tauro"),
    GEMINI("双子座", "Gemini", "Gémeaux", "Zwillinge", "Gemelli", "Géminis"),
    CANCER("巨蟹座", "Cancer", "Cancer", "Krebs", "Cancro", "Cáncer"),
    LEO("狮子座", "Leo", "Lion", "Löwe", "Leone", "Leo"),
    VIRGO("处女座", "Virgo", "Vierge", "Jungfrau", "Vergine", "Virgo"),
    LIBRA("天秤座", "Libra", "Balance", "Waage", "Bilancia", "Libra"),
    SCORPIO("天蝎座", "Scorpio", "Scorpion", "Skorpion", "Scorpione", "Escorpio"),
    SAGITTARIUS("射手座", "Sagittarius", "Sagittaire", "Schütze", "Sagittario", "Sagitario"),
    CAPRICORN("摩羯座", "Capricorn", "Capricorne", "Steinbock", "Capricorno", "Capricornio"),
    AQUARIUS("水瓶座", "Aquarius", "Verseau", "Wassermann", "Acquario", "Acuario"),
    PISCES("双鱼座", "Pisces", "Poissons", "Fische", "Pesci", "Piscis");

    private final String chinese;
    private final String english;
    private final String french;
    private final String german;
    private final String italian;
    private final String spanish;

    ZodiacSign(String chinese, String english, String french, String german, String italian, String spanish) {
        this.chinese = chinese;
        this.english = english;
        this.french = french;
        this.german = german;
        this.italian = italian;
        this.spanish = spanish;
    }

    public static ZodiacSign getByName(String name) {
        if (name == null) {
            return null;
        }
        for (ZodiacSign sign : values()) {
            if (name.contains(sign.chinese) || name.contains(sign.english) || name.contains(sign.french)
                    || name.contains(sign.german) || name.contains(sign.italian) || name.contains(sign.spanish)) {
                return sign;
            }
        }
        return null;
    }
}
