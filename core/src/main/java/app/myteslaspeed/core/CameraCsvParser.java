package app.myteslaspeed.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 解析警政署「測速執法設置點」CSV。
 * 欄位：CityName,RegionName,Address,DeptNm,BranchNm,Longitude,Latitude,direct,limit
 */
public final class CameraCsvParser {
    private CameraCsvParser() {}

    public static List<Camera> parse(Reader reader) throws IOException {
        BufferedReader in = new BufferedReader(reader);
        String header = in.readLine();
        if (header == null) return new ArrayList<>();
        if (header.startsWith("﻿")) header = header.substring(1);
        List<String> cols = splitLine(header);
        Map<String, Integer> idx = new HashMap<>();
        for (int i = 0; i < cols.size(); i++) idx.put(cols.get(i).trim(), i);
        int cCity = col(idx, "CityName"), cAddr = col(idx, "Address"), cLon = col(idx, "Longitude"),
            cLat = col(idx, "Latitude"), cDir = col(idx, "direct"), cLimit = col(idx, "limit");
        int cDept = idx.getOrDefault("DeptNm", -1);
        List<Camera> out = new ArrayList<>();
        String line;
        while ((line = in.readLine()) != null) {
            if (line.trim().isEmpty()) continue;
            List<String> f = splitLine(line);
            try {
                double lon = Double.parseDouble(get(f, cLon));
                double lat = Double.parseDouble(get(f, cLat));
                // 台灣含離島大約在這個範圍；有些資料經緯度填反，順手修正。
                if (lat > 100 && lon < 30) { double tmp = lat; lat = lon; lon = tmp; }
                if (lat < 21 || lat > 27 || lon < 117 || lon > 123) continue;
                String dir = get(f, cDir);
                int limit = DirectionParser.parseLimit(get(f, cLimit));
                boolean section = dir.contains("區間") || get(f, cAddr).contains("區間");
                out.add(new Camera(get(f, cCity), get(f, cAddr), lat, lon,
                        DirectionParser.parse(dir), limit, section, dir, cDept < 0 ? "" : get(f, cDept)));
            } catch (NumberFormatException ignored) {
                // 座標不完整的資料跳過
            }
        }
        return out;
    }

    private static int col(Map<String, Integer> idx, String name) throws IOException {
        Integer i = idx.get(name);
        if (i == null) throw new IOException("測速資料缺少欄位：" + name);
        return i;
    }

    private static String get(List<String> f, int i) { return i < f.size() ? f.get(i).trim() : ""; }

    /** 支援雙引號包住、含逗號的欄位。 */
    static List<String> splitLine(String line) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < line.length() && line.charAt(i + 1) == '"') { cur.append('"'); i++; }
                else if (c == '"') quoted = false;
                else cur.append(c);
            } else if (c == '"') quoted = true;
            else if (c == ',') { out.add(cur.toString()); cur.setLength(0); }
            else cur.append(c);
        }
        out.add(cur.toString());
        return out;
    }
}
