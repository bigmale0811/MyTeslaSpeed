package app.myteslaspeed.core;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 從區間測速的地址文字估算路段長度，例如：
 * 「台9線68k+600m至56k+600m」→ 12000 公尺、「台3線82.2公里至84.3公里」→ 2100 公尺、
 * 「台26線尖山段8.5-13.7K」→ 5200 公尺。看不出來時回傳 -1。
 * 有多段（「及」）時只取第一段。
 */
public final class SectionLength {
    private SectionLength() {}

    private static final String NUM = "(\\d+(?:\\.\\d+)?)";
    private static final String UNIT = "\\s*(?:[kK](?:\\s*\\+\\s*(\\d+)\\s*[mM])?|公里)?";
    private static final Pattern RANGE = Pattern.compile(
            "(?<![\\d.])" + NUM + UNIT + "\\s*(?:至|-|－|~|～|到)[^\\d及]{0,8}?(?:[臺台]\\d+[甲乙丙丁]?線)?\\s*" + NUM + UNIT);

    public static int meters(String address) {
        if (address == null) return -1;
        Matcher m = RANGE.matcher(address);
        while (m.find()) {
            double a = km(m.group(1), m.group(2));
            double b = km(m.group(3), m.group(4));
            double len = Math.abs(a - b) * 1000;
            if (len >= 300 && len <= 30000) return (int) Math.round(len);
        }
        return -1;
    }

    private static double km(String number, String extraMeters) {
        double v = Double.parseDouble(number);
        if (extraMeters != null) v += Integer.parseInt(extraMeters) / 1000.0;
        return v;
    }
}
