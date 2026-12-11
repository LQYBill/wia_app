package org.jeecg.modules.business.domain.api.shouman;

import lombok.Getter;

import java.util.Locale;

@Getter
public enum HeartColor {

    BLACK("黑色爱心", "Black Heart", "Coeur noir", "Schwarzes Herz", "Cuore nero", "Corazón negro"),
    RED("红色爱心", "Red Heart", "Coeur rouge", "Rotes Herz", "Cuore rosso", "Corazón rojo"),
    PINK("粉色爱心", "Pink Heart", "Coeur rose", "Rosa Herz", "Cuore rosa", "Corazón rosa");

    private final String chinese;
    private final String english;
    private final String french;
    private final String german;
    private final String italian;
    private final String spanish;

    HeartColor(String chinese, String english, String french, String german, String italian, String spanish) {
        this.chinese = chinese;
        this.english = english;
        this.french = french;
        this.german = german;
        this.italian = italian;
        this.spanish = spanish;
    }

    public static HeartColor getByName(String name) {
        if (name == null) {
            return null;
        }
        String normalizedName = name.toLowerCase(Locale.ROOT);
        for (HeartColor heart : values()) {
            if (normalizedName.contains(heart.chinese)
                    || normalizedName.contains(heart.english.toLowerCase(Locale.ROOT))
                    || normalizedName.contains(heart.french.toLowerCase(Locale.ROOT))
                    || normalizedName.contains(heart.german.toLowerCase(Locale.ROOT))
                    || normalizedName.contains(heart.italian.toLowerCase(Locale.ROOT))
                    || normalizedName.contains(heart.spanish.toLowerCase(Locale.ROOT))) {
                return heart;
            }
        }
        return null;
    }
}
