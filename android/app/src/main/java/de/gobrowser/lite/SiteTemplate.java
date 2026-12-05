package de.gobrowser.lite;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Eine Portal-Vorlage (assets/sites/*.json). Beispiel:
 * {
 *   "id": "xvideos", "name": "XVIDEOS", "color": "#c62828",
 *   "home":     "https://www.xvideos.com/new/{page}",  "pageStart": 0,
 *   "search":   "https://www.xvideos.com/?k={q}&p={page}",
 *   "vrHome":   "https://www.xvideos.com/tags/vr/{page}", "vrHomeFirst": "https://www.xvideos.com/tags/vr",
 *   "vrSearch": "https://www.xvideos.com/?k=vr+{q}&p={page}",
 *   "tagUrl":   "https://www.xvideos.com/tags/{tag}/{page}", "tagFirst": "https://www.xvideos.com/tags/{tag}",
 *   "videoUrl": "xvideos\\.com/video(\\.[a-z0-9]+|\\d+)/",
 *   "sources":  [ ... ]
 * }
 * Titel, Vorschaubild, Dauer, Tags und "Aehnliche Videos" findet die Engine automatisch.
 */
public final class SiteTemplate {

    public static final class SourceRule {
        public String type;          // regex | json | custom
        public String pattern;       // regex
        public String label;         // regex
        public boolean hls;          // regex: Treffer ist HLS -> in Qualitaeten zerlegen
        public int max = 0;          // regex: nur die ersten N Treffer (0 = alle)
        public String marker;        // json
        public String urlField = "videoUrl", qualityField = "quality", formatField = "format";
        public List<String> remoteFormats = new ArrayList<>();
        public List<String> skipFormats = new ArrayList<>();
        public String name;          // custom
        Pattern compiled;
    }

    /** Optionale JSON-Liste in der Seite (Listen, die erst per JavaScript gebaut werden). */
    public static final class JsonList {
        public String marker, url = "url", title = "title", thumb = "thumb", duration = "duration";
    }

    public String id, name, color = "#444444", home, search;
    public String homeFirst, searchFirst;
    /** Optionale VR-Routen des Portals (VR-Startseite, VR-Suche, VR+Kategorie) sowie Tag-Seiten. */
    public String vrHome, vrHomeFirst, vrSearch, vrSearchFirst, vrCatUrl, vrCatFirst;
    public String tagUrl, tagFirst;

    public final List<JsonList> jsonLists = new ArrayList<>();
    public int pageStart = 1;
    public Pattern videoUrl;
    public final List<SourceRule> sources = new ArrayList<>();
    public final List<String> title = new ArrayList<>();
    public final List<String[]> thumbReplace = new ArrayList<>();
    public String note = "";

    /** Rubriken wie "Top bewertet", "4K", "VR" – eigene Listen-URL mit {page}. */
    public static final class Section {
        public String name, url, first;
    }
    public final List<Section> sections = new ArrayList<>();

    /** Sortierung der Suchergebnisse: key = relevanz-unabhaengiger Name (new/top/views/long), URL-Schablonen wie bei search. */
    public static final class Sort {
        public String key, search, searchFirst, vrSearch, vrSearchFirst;
    }
    public final List<Sort> sorts = new ArrayList<>();

    /** Optional je Portal: eigenes Suchwort fuer die Ausrichtung, z.B. "orient": {"trans": "shemale"}. Standard: "gay" / "trans". */
    public final java.util.Map<String, String> orientWords = new java.util.HashMap<>();

    /** Suchwort der aktuell gewaehlten Ausrichtung ("" = Straight, nichts voranstellen). */
    public String orientWord() {
        String o = Prefs.orient();
        if ("straight".equals(o)) return "";
        String w = orientWords.get(o);
        return w != null && !w.isEmpty() ? w : o;
    }
    /** Kategorien: eine URL-Schablone mit {cat} und {page} + Liste der Kategorie-Kuerzel. */
    public String catUrl, catFirst;
    public final List<String[]> categories = new ArrayList<>();   // {slug, Anzeigename}

    private static final Pattern LEADING_VR = Pattern.compile("(?i)^vr[\\s+\\-_]+");
    private static final Pattern HAS_VR_WORD = Pattern.compile("(?i)(?:^|[\\s+\\-_])vr(?:$|[\\s+\\-_0-9])");

    public static SiteTemplate parse(JSONObject j) throws org.json.JSONException {
        SiteTemplate t = new SiteTemplate();
        t.id = j.getString("id");
        t.name = j.optString("name", t.id);
        t.color = j.optString("color", t.color);
        t.home = j.optString("home", null);
        t.homeFirst = j.optString("homeFirst", null);
        t.search = j.optString("search", null);
        t.searchFirst = j.optString("searchFirst", null);
        t.vrHome = j.optString("vrHome", null);
        t.vrHomeFirst = j.optString("vrHomeFirst", null);
        t.vrSearch = j.optString("vrSearch", null);
        t.vrSearchFirst = j.optString("vrSearchFirst", null);
        t.vrCatUrl = j.optString("vrCatUrl", null);
        t.vrCatFirst = j.optString("vrCatFirst", null);
        t.tagUrl = j.optString("tagUrl", null);
        t.tagFirst = j.optString("tagFirst", null);
        t.pageStart = j.optInt("pageStart", 1);
        t.note = j.optString("note", "");
        t.videoUrl = Pattern.compile(j.getString("videoUrl"), Pattern.CASE_INSENSITIVE);

        JSONArray src = j.optJSONArray("sources");
        if (src != null) {
            for (int i = 0; i < src.length(); i++) {
                JSONObject s = src.getJSONObject(i);
                SourceRule r = new SourceRule();
                r.type = s.optString("type", "regex");
                r.pattern = s.optString("pattern", null);
                r.label = s.optString("label", null);
                r.hls = s.optBoolean("hls", false);
                r.max = s.optInt("max", 0);
                r.marker = s.optString("marker", null);
                r.urlField = s.optString("url", r.urlField);
                r.qualityField = s.optString("quality", r.qualityField);
                r.formatField = s.optString("format", r.formatField);
                r.name = s.optString("name", null);
                JSONArray rf = s.optJSONArray("remoteFormats");
                if (rf != null) for (int k = 0; k < rf.length(); k++) r.remoteFormats.add(rf.getString(k));
                JSONArray sf = s.optJSONArray("skipFormats");
                if (sf != null) for (int k = 0; k < sf.length(); k++) r.skipFormats.add(sf.getString(k));
                if (r.pattern != null) r.compiled = Pattern.compile(r.pattern, Pattern.CASE_INSENSITIVE);
                t.sources.add(r);
            }
        }
        JSONArray jl = j.optJSONArray("jsonLists");
        if (jl != null) for (int i = 0; i < jl.length(); i++) {
            JSONObject o = jl.getJSONObject(i);
            JsonList l = new JsonList();
            l.marker = o.getString("marker");
            l.url = o.optString("url", l.url);
            l.title = o.optString("title", l.title);
            l.thumb = o.optString("thumb", l.thumb);
            l.duration = o.optString("duration", l.duration);
            t.jsonLists.add(l);
        }
        JSONArray se = j.optJSONArray("sections");
        if (se != null) for (int i = 0; i < se.length(); i++) {
            JSONObject o = se.getJSONObject(i);
            Section s = new Section();
            s.name = o.getString("name");
            s.url = o.getString("url");
            s.first = o.optString("first", null);
            t.sections.add(s);
        }
        JSONArray so = j.optJSONArray("sorts");
        if (so != null) for (int i = 0; i < so.length(); i++) {
            JSONObject o = so.getJSONObject(i);
            Sort x = new Sort();
            x.key = o.getString("key");
            x.search = o.optString("search", null);
            x.searchFirst = o.optString("searchFirst", null);
            x.vrSearch = o.optString("vrSearch", null);
            x.vrSearchFirst = o.optString("vrSearchFirst", null);
            t.sorts.add(x);
        }
        JSONObject orj = j.optJSONObject("orient");
        if (orj != null) {
            for (String k : new String[]{"gay", "trans"}) {
                String w = orj.optString(k, "");
                if (!w.isEmpty()) t.orientWords.put(k, w);
            }
        }
        JSONObject ca = j.optJSONObject("categories");
        if (ca != null) {
            t.catUrl = ca.getString("url");
            t.catFirst = ca.optString("first", null);
            if (ca.has("vrUrl")) t.vrCatUrl = ca.optString("vrUrl", t.vrCatUrl);
            if (ca.has("vrFirst")) t.vrCatFirst = ca.optString("vrFirst", t.vrCatFirst);
            JSONArray li = ca.optJSONArray("list");
            if (li != null) for (int i = 0; i < li.length(); i++) {
                Object o = li.get(i);
                String slug, label;
                if (o instanceof JSONArray) { slug = ((JSONArray) o).getString(0); label = ((JSONArray) o).getString(1); }
                else { slug = String.valueOf(o); label = prettyName(slug); }
                t.categories.add(new String[]{slug, label});
            }
        }
        JSONArray ti = j.optJSONArray("title");
        if (ti != null) for (int i = 0; i < ti.length(); i++) t.title.add(ti.getString(i));
        JSONArray tr = j.optJSONArray("thumbReplace");
        if (tr != null) for (int i = 0; i < tr.length(); i++) {
            JSONArray p = tr.getJSONArray(i);
            t.thumbReplace.add(new String[]{p.getString(0), p.getString(1)});
        }
        return t;
    }

    public boolean isVideoUrl(String url) {
        return url != null && videoUrl.matcher(url).find();
    }

    public boolean hasVr() {
        return vrHome != null || vrSearch != null || search != null;
    }

    /** "big-tits" -> "Big Tits" */
    public static String prettyName(String slug) {
        StringBuilder b = new StringBuilder();
        for (String w : slug.replace('_', '-').split("-")) {
            if (w.isEmpty()) continue;
            if (b.length() > 0) b.append(' ');
            b.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return b.toString();
    }

    public Section section(int sec) {
        return sec >= 0 && sec < sections.size() ? sections.get(sec) : null;
    }

    /** Rubrikname in der aktuellen Sprache (Uebersetzung "sec.<Name>", sonst der Name aus der Vorlage). */
    public String secName(Section s) {
        String k = "sec." + s.name;
        String v = Lang.t(k);
        return v.equals(k) ? s.name : v;
    }

    public String categoryName(String cat) {
        for (String[] c : categories) if (c[0].equals(cat)) return c[1];
        return prettyName(cat);
    }

    public String listUrl(String query, int page) {
        return listUrl(query, page, -1, null, null, false);
    }

    public String listUrl(String query, int page, int sec, String cat) {
        return listUrl(query, page, sec, cat, null, false);
    }

    /** Listen-URL: Suche > Tag > Kategorie > Rubrik > (VR-)Neueste. */
    public String listUrl(String query, int page, int sec, String cat, String tag, boolean vrOnly) {
        return listUrl(query, page, sec, -1, cat, tag, vrOnly);
    }

    /** Wie oben, plus Sortierung srt (Index in sorts, nur bei Suche; -1 = Relevanz). */
    public String listUrl(String query, int page, int sec, int srt, String cat, String tag, boolean vrOnly) {
        boolean first = page <= pageStart;
        String tpl = null;
        // Ausrichtung (Gay/Trans): Suchwort voranstellen. Tags/Kategorien werden zur Suche, Rubriken entfallen.
        String ow = orientWord();
        if (!ow.isEmpty()) {
            String base = query != null && !query.trim().isEmpty() ? query.trim()
                    : tag != null && !tag.trim().isEmpty() ? tag.trim().replace('-', ' ')
                    : cat != null && !cat.isEmpty() ? categoryName(cat) : "";
            query = (ow + " " + base).trim();
            tag = null; cat = null; sec = -1;
        }
        Section s = section(sec);

        if (query != null && !query.trim().isEmpty()) {
            String clean = query.trim();
            Sort so = srt >= 0 && srt < sorts.size() ? sorts.get(srt) : null;
            if (so != null) {
                String sTpl = vrOnly && so.vrSearch != null ? (first && so.vrSearchFirst != null ? so.vrSearchFirst : so.vrSearch)
                        : !vrOnly && so.search != null ? (first && so.searchFirst != null ? so.searchFirst : so.search) : null;
                if (sTpl != null) {
                    String qq = vrOnly && so.vrSearch == null && !HAS_VR_WORD.matcher(clean).find() ? "vr " + clean : clean;
                    return fillQuery(sTpl, qq).replace("{page}", String.valueOf(page));
                }
            }
            if (vrOnly && vrSearch != null) {
                tpl = first && vrSearchFirst != null ? vrSearchFirst : vrSearch;
                // Falls die Schablone schon "vr-" oder "vr+" enthaelt, doppeltes "vr " am Anfang vermeiden
                String stripped = (tpl.toLowerCase(Locale.ROOT).contains("vr-") || tpl.toLowerCase(Locale.ROOT).contains("vr+"))
                        ? LEADING_VR.matcher(clean).replaceFirst("").trim() : clean;
                if (stripped.isEmpty()) {
                    if (vrHome != null) {
                        tpl = first && vrHomeFirst != null ? vrHomeFirst : vrHome;
                        return tpl.replace("{page}", String.valueOf(page));
                    }
                    stripped = "vr";
                }
                tpl = fillQuery(tpl, stripped);
            } else {
                if (search == null) return null;
                if (vrOnly && !HAS_VR_WORD.matcher(clean).find()) clean = "vr " + clean;
                tpl = fillQuery(first && searchFirst != null ? searchFirst : search, clean);
            }
        } else if (tag != null && !tag.trim().isEmpty()) {
            String tg = tag.trim().toLowerCase(Locale.ROOT).replace(' ', '-').replaceAll("[^a-z0-9_\\-]", "");
            if (tg.isEmpty()) return listUrl(null, page, -1, null, null, vrOnly);
            if (vrOnly && !tg.contains("vr") && (vrSearch != null || search != null)) {
                return listUrl(tg.replace('-', ' '), page, -1, null, null, true);
            }
            if (tagUrl != null) {
                tpl = (first && tagFirst != null ? tagFirst : tagUrl).replace("{tag}", tg);
            } else if (search != null || vrSearch != null) {
                return listUrl(tg.replace('-', ' '), page, -1, null, null, vrOnly);
            }
        } else if (cat != null && !cat.isEmpty()) {
            String c = cat.replaceAll("[^A-Za-z0-9_\\-]", "");
            if (vrOnly && vrCatUrl != null) {
                tpl = (first && vrCatFirst != null ? vrCatFirst : vrCatUrl).replace("{cat}", c);
            } else if (vrOnly && !c.toLowerCase(Locale.ROOT).contains("vr") && (vrSearch != null || search != null)) {
                return listUrl(c.replace('-', ' '), page, -1, null, null, true);
            } else if (catUrl != null) {
                tpl = (first && catFirst != null ? catFirst : catUrl).replace("{cat}", c);
            }
        } else if (s != null) {
            tpl = first && s.first != null ? s.first : s.url;
        } else if (vrOnly) {
            if (vrHome != null) {
                tpl = first && vrHomeFirst != null ? vrHomeFirst : vrHome;
            } else {
                for (Section secItem : sections) {
                    if (secItem.name.toLowerCase(Locale.ROOT).contains("vr")) {
                        tpl = first && secItem.first != null ? secItem.first : secItem.url;
                        break;
                    }
                }
                if (tpl == null && search != null) return listUrl("vr", page, -1, null, null, false);
            }
        }

        if (tpl == null) tpl = first && homeFirst != null ? homeFirst : home;
        return tpl == null ? null : tpl.replace("{page}", String.valueOf(page));
    }

    private static String fillQuery(String tpl, String qRaw) {
        String qEnc = PageRewriter.enc(qRaw);
        String qDash = qRaw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        if (qDash.isEmpty()) qDash = qEnc;
        return tpl.replace("{q}", qEnc).replace("{q-}", qDash);
    }
}
