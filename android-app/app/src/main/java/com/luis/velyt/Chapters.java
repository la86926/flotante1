package com.luis.velyt;

import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Secciones (capítulos) de un video de YouTube. La app de YouTube no las comparte con otras apps,
 * así que se buscan en la página pública del video: primero se ubica el video por su título y
 * duración, y luego se leen sus capítulos. Sin dependencias de Android (se prueba en el servidor).
 */
final class Chapters {

    static final class Item {
        final long startMs;
        final String title;
        Item(long startMs, String title) { this.startMs = startMs; this.title = title; }
    }

    static final class Result {
        String videoId, source = "none", error, diag = "";
        final List<Item> items = new ArrayList<>();
    }

    static final class Video {
        final String id, title;
        final long secs;
        Video(String id, String title, long secs) { this.id = id; this.title = title; this.secs = secs; }
    }

    private static final String UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
            + "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";
    private static final Pattern ID = Pattern.compile("^[A-Za-z0-9_-]{11}$");

    /** Busca las secciones del video. knownId puede ser null. */
    static Result fetch(String base, String knownId, String title, String channel, long durMs) {
        Result r = new Result();
        try {
            String id = knownId != null && ID.matcher(knownId).matches() ? knownId : null;
            if (id == null && title != null) {
                List<String> qs = new ArrayList<>();
                if (channel != null && !channel.isEmpty()) qs.add(title + " " + channel);
                qs.add(title);
                for (String q : qs) {
                    List<Video> vs = searchVideos(get(base + "/results?search_query=" + URLEncoder.encode(q, "UTF-8")));
                    StringBuilder d = new StringBuilder(" busqueda=" + vs.size());
                    for (int i = 0; i < Math.min(3, vs.size()); i++) {
                        Video v = vs.get(i);
                        d.append(" [").append(v.id).append(' ').append(v.secs).append("s ")
                         .append(String.format(Locale.US, "%.2f", similarity(v.title, title))).append(' ')
                         .append(v.title.length() > 40 ? v.title.substring(0, 40) : v.title).append(']');
                    }
                    r.diag += d;
                    id = match(vs, title, durMs);
                    if (id != null) break;
                }
            }
            if (id == null) { r.error = "video_no_encontrado"; return r; }
            r.videoId = id;
            parseWatch(get(base + "/watch?v=" + id + "&hl=es"), r);
        } catch (Exception e) {
            r.error = e.getClass().getSimpleName() + ": " + e.getMessage();
        }
        return r;
    }

    // ---------- Búsqueda ----------

    static List<Video> searchVideos(String html) throws Exception {
        List<Video> out = new ArrayList<>();
        Object data = json(html, "ytInitialData");
        if (data != null) walkSearch(data, out, 0);
        return out;
    }

    private static void walkSearch(Object o, List<Video> out, int depth) {
        if (depth > 60 || out.size() >= 25) return;
        if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            JSONObject v = j.optJSONObject("videoRenderer");
            if (v != null && v.has("videoId")) {
                String t = text(v.opt("title"));
                long secs = -1;
                Object len = v.opt("lengthText");
                if (len != null) secs = parseClock(text(len));
                out.add(new Video(v.optString("videoId"), t, secs));
                return;
            }
            JSONArray names = j.names();
            if (names != null) for (int i = 0; i < names.length(); i++) walkSearch(j.opt(names.optString(i)), out, depth + 1);
        } else if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) walkSearch(a.opt(i), out, depth + 1);
        }
    }

    static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    /** Título simplificado: minúsculas, sin tildes, sin signos ni emojis. */
    static String loose(String s) {
        if (s == null) return "";
        String n = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    /** Parecido entre dos títulos (0 a 1), por palabras en común. */
    static double similarity(String a, String b) {
        String x = loose(a), y = loose(b);
        if (x.isEmpty() || y.isEmpty()) return 0;
        if (x.equals(y)) return 1;
        java.util.Set<String> A = new java.util.HashSet<>(java.util.Arrays.asList(x.split(" ")));
        java.util.Set<String> B = new java.util.HashSet<>(java.util.Arrays.asList(y.split(" ")));
        int inter = 0;
        for (String w : A) if (B.contains(w)) inter++;
        double jac = inter / (double) (A.size() + B.size() - inter);
        double cont = inter / (double) Math.min(A.size(), B.size());
        return Math.max(jac, 0.85 * cont);
    }

    /** El video que coincide por título y duración (a 3 s). null si no hay uno confiable. */
    static String match(List<Video> vs, String title, long durMs) {
        long d = durMs > 0 ? durMs / 1000 : -1;
        String best = null;
        double bestScore = 0;
        for (Video v : vs) {
            double sim = similarity(v.title, title);
            boolean sameD = d > 0 && v.secs > 0 && Math.abs(v.secs - d) <= 3;
            double score;
            if (sameD) score = sim >= 0.45 ? 1 + sim : 0;      // la duración coincide: basta un título parecido
            else if (d <= 0 || v.secs <= 0) score = sim >= 0.9 ? sim : 0; // sin duración: título casi igual
            else score = 0;                                     // duraciones distintas: es otro video
            if (score > bestScore) { bestScore = score; best = v.id; }
        }
        return best;
    }

    // ---------- Página del video ----------

    static void parseWatch(String html, Result r) throws Exception {
        Object data = json(html, "ytInitialData");
        List<Item> ch = new ArrayList<>();
        if (data != null) walkChapters(data, ch, 0, "chapterRenderer");
        if (ch.size() >= 2) { finish(r, ch, "capitulos"); return; }
        ch.clear();
        if (data != null) walkChapters(data, ch, 0, "macroMarkersListItemRenderer");
        if (ch.size() >= 2) { finish(r, ch, "momentos"); return; }
        Object player = json(html, "ytInitialPlayerResponse");
        String desc = null;
        if (player instanceof JSONObject) {
            JSONObject vd = ((JSONObject) player).optJSONObject("videoDetails");
            if (vd != null) desc = vd.optString("shortDescription", null);
        }
        List<Item> fromDesc = fromDescription(desc);
        if (fromDesc.size() >= 2) finish(r, fromDesc, "descripcion");
    }

    private static void finish(Result r, List<Item> ch, String src) {
        List<Item> clean = new ArrayList<>();
        long last = -1;
        for (Item i : ch) {
            if (i.startMs <= last || i.title.isEmpty()) continue; // ordenadas y sin repetidas
            clean.add(i);
            last = i.startMs;
        }
        if (clean.size() < 2) return;
        r.items.addAll(clean);
        r.source = src;
    }

    private static void walkChapters(Object o, List<Item> out, int depth, String key) {
        if (depth > 80 || out.size() > 300) return;
        if (o instanceof JSONObject) {
            JSONObject j = (JSONObject) o;
            JSONObject c = j.optJSONObject(key);
            if (c != null) {
                String t = text(c.opt("title"));
                long ms = c.optLong("timeRangeStartMillis", -1);
                if (ms < 0) {
                    long s = parseClock(text(c.opt("timeDescription")));
                    ms = s >= 0 ? s * 1000 : -1;
                }
                if (ms >= 0 && t != null) out.add(new Item(ms, t.trim()));
                return;
            }
            JSONArray names = j.names();
            if (names != null) for (int i = 0; i < names.length(); i++) walkChapters(j.opt(names.optString(i)), out, depth + 1, key);
        } else if (o instanceof JSONArray) {
            JSONArray a = (JSONArray) o;
            for (int i = 0; i < a.length(); i++) walkChapters(a.opt(i), out, depth + 1, key);
        }
    }

    private static final Pattern DESC = Pattern.compile(
            "^\\s*(?:[•\\-–—*]\\s*)?\\(?((?:\\d{1,2}:)?\\d{1,2}:\\d{2})\\)?\\s*[-–—:|.]?\\s*(.{1,120})$");

    static List<Item> fromDescription(String desc) {
        List<Item> out = new ArrayList<>();
        if (desc == null) return out;
        for (String line : desc.split("\n")) {
            Matcher m = DESC.matcher(line.trim());
            if (!m.matches()) continue;
            long s = parseClock(m.group(1));
            if (s >= 0) out.add(new Item(s * 1000, m.group(2).trim()));
        }
        if (out.isEmpty() || out.get(0).startMs != 0) out.clear(); // YouTube exige empezar en 0:00
        return out;
    }

    // ---------- Utilidades ----------

    static long parseClock(String s) {
        if (s == null) return -1;
        Matcher m = Pattern.compile("(\\d+(?::\\d{1,2}){1,2})").matcher(s);
        if (!m.find()) return -1;
        long t = 0;
        for (String p : m.group(1).split(":")) t = t * 60 + Long.parseLong(p);
        return t;
    }

    static String text(Object o) {
        if (o instanceof String) return (String) o;
        if (!(o instanceof JSONObject)) return null;
        JSONObject j = (JSONObject) o;
        if (j.has("simpleText")) return j.optString("simpleText");
        JSONArray runs = j.optJSONArray("runs");
        if (runs == null) return null;
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < runs.length(); i++) {
            JSONObject r = runs.optJSONObject(i);
            if (r != null) b.append(r.optString("text"));
        }
        return b.toString();
    }

    /** El objeto JSON asignado a la variable indicada dentro del HTML (p. ej. ytInitialData = {...}). */
    static Object json(String html, String var) {
        int from = 0;
        while (true) {
            int i = html.indexOf(var, from);
            if (i < 0) return null;
            int j = i + var.length();
            while (j < html.length() && (html.charAt(j) == ' ' || html.charAt(j) == '"' || html.charAt(j) == ']')) j++;
            if (j < html.length() && html.charAt(j) == '=') {
                j++;
                while (j < html.length() && html.charAt(j) == ' ') j++;
                if (j < html.length() && html.charAt(j) == '{') {
                    try { return new JSONTokener(html.substring(j)).nextValue(); } catch (Exception ignored) { }
                }
            }
            from = i + var.length();
        }
    }

    static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(8000);
            c.setReadTimeout(12000);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Accept-Language", "es-419,es;q=0.9");
            c.setRequestProperty("Cookie", "CONSENT=YES+cb; SOCS=CAI");
            int code = c.getResponseCode();
            if (code != 200) throw new IllegalStateException("http " + code);
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream b = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) > 0 && b.size() < 8_000_000) b.write(buf, 0, n);
                return b.toString("UTF-8");
            }
        } finally {
            c.disconnect();
        }
    }
}
