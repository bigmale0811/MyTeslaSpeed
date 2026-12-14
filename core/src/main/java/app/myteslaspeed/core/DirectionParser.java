package app.myteslaspeed.core;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把警政署資料裡寫法不統一的「拍攝方向」轉成行車方向（度）。
 * 看不懂或雙向時回傳空陣列，代表兩個方向都提醒，寧可多報不要漏報。
 */
public final class DirectionParser {
    private DirectionParser() {}

    private static final String DIR = "(東北|東南|西北|西南|東|西|南|北)";
    private static final Pattern FROM_TO = Pattern.compile(DIR + "[往向至到]" + DIR);
    private static final Pattern SINGLE = Pattern.compile(DIR + "(向|行|方向)");

    public static double[] parse(String text) {
        if (text == null) return new double[0];
        String t = text.replaceAll("\\(.*?\\)|（.*?）", "").replace(" ", "");
        if (t.isEmpty() || t.contains("雙向") || t.contains("多向")) return new double[0];
        Set<Double> out = new LinkedHashSet<>();
        if (t.contains("北上")) out.add(0.0);
        if (t.contains("南下")) out.add(180.0);
        if (t.contains("東西向")) { out.add(90.0); out.add(270.0); t = t.replace("東西向", ""); }
        if (t.contains("南北向")) { out.add(0.0); out.add(180.0); t = t.replace("南北向", ""); }
        Matcher m = FROM_TO.matcher(t);
        boolean any = false;
        while (m.find()) { out.add(deg(m.group(2))); any = true; }
        if (!any) {
            Matcher s = SINGLE.matcher(t);
            while (s.find()) out.add(deg(s.group(1)));
        }
        double[] r = new double[out.size()];
        int i = 0;
        for (double d : out) r[i++] = d;
        return r;
    }

    static double deg(String d) {
        switch (d) {
            case "北": return 0;
            case "東北": return 45;
            case "東": return 90;
            case "東南": return 135;
            case "南": return 180;
            case "西南": return 225;
            case "西": return 270;
            case "西北": return 315;
            default: throw new IllegalArgumentException(d);
        }
    }

    /** 資料裡的速限欄位偶爾是「南向60北向70」這種寫法，取最小值比較保險。 */
    public static int parseLimit(String text) {
        if (text == null) return 0;
        Matcher m = Pattern.compile("\\d+").matcher(text);
        List<Integer> nums = new ArrayList<>();
        while (m.find()) nums.add(Integer.parseInt(m.group()));
        int best = 0;
        for (int n : nums) if (n >= 10 && n <= 130 && (best == 0 || n < best)) best = n;
        return best;
    }
}
