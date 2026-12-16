package app.myteslaspeed.core;

import java.util.regex.Pattern;

/**
 * 從測速資料的地址、承辦單位和速限，推測這支測速在哪一種路上。
 * 開放資料沒有「道路種類」欄位，只能看文字；看不出來的算一般道路。
 */
public enum RoadType {
    FREEWAY("國道"), EXPRESSWAY("快速道路"), ELEVATED("高架"), SURFACE("平面道路"), LOCAL("");

    /** 播報時加在「測速照相」前面的字，一般道路不加。 */
    public final String spoken;

    RoadType(String spoken) { this.spoken = spoken; }

    // 台61～台88 線是西部濱海、東西向快速公路。
    private static final Pattern EXPRESS_ROUTE = Pattern.compile("[台臺](6[1-8]|7[0-8]|8[0-8])(甲|乙)?線");
    private static final Pattern FREEWAY_ROUTE = Pattern.compile("國道|國[1-8]號|國[1-8](?![0-9])|高速公路");

    public static RoadType classify(String address, String dept, int limit) {
        String a = address == null ? "" : address;
        String d = dept == null ? "" : dept;
        // 「高架下」「橋下」「平面」是高架旁邊的平面道路。
        boolean underElevated = a.contains("高架下") || a.contains("橋下") || a.contains("平面");
        if (underElevated) return SURFACE;
        if (a.contains("高架")) return ELEVATED;
        if (d.contains("國道") || FREEWAY_ROUTE.matcher(a).find()) return FREEWAY;
        if (a.contains("快速") || EXPRESS_ROUTE.matcher(a).find()) return EXPRESSWAY;
        return LOCAL;
    }

    /** 國道、快速道路、速限 80 以上的高架和速限 90 以上的路提早到 1 公里預告；其他 500 公尺。 */
    public int approachMeters(int limit) {
        if (this == FREEWAY || this == EXPRESSWAY) return 1000;
        if (this == ELEVATED && limit >= 80) return 1000;
        if (limit >= 90) return 1000;
        return 500;
    }
}
