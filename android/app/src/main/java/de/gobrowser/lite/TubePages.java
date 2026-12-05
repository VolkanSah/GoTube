package de.gobrowser.lite;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * HTML fuer "Go Tube" (ab 2.3: neues Design, zweisprachig, Filter bleiben beim Umschalten erhalten).
 * Laeuft in Chromium 61 (Go-WebView), im Oculus Browser und im PC-Browser.
 * Strikt ES5-JavaScript, kein Flexbox-gap, kein aspect-ratio, kein min()/clamp(). CSS-Grid und Variablen sind ab Chromium 57 ok.
 *
 * Filter-Regeln (damit nichts mehr "zurueckspringt"):
 *   - Suche, Tag, Kategorie und Rubrik schliessen sich gegenseitig aus (die zuletzt gewaehlte gewinnt).
 *   - "Nur VR" und die Sortierung bleiben ueber ALLE Umschalter, Tabs, Logo und Suche erhalten.
 *   - Jeder aktive Filter steht als Pille mit X in der Filterzeile und laesst sich einzeln entfernen.
 */
public final class TubePages {
    private TubePages() {}

    private static String L(String key) { return Lang.t(key); }

    /** HTML-Escape fuer Text UND Attribute (auch ' und "), weil die Seiten mit '...'-Attributen gebaut sind. */
    private static String e(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&': b.append("&amp;"); break;
                case '<': b.append("&lt;"); break;
                case '>': b.append("&gt;"); break;
                case '"': b.append("&quot;"); break;
                case '\'': b.append("&#39;"); break;
                default: b.append(c);
            }
        }
        return b.toString();
    }

    private static String enc(String s) { return PageRewriter.enc(s); }

    // ------------------------------------------------------------------ Design
    private static final String CSS =
            ":root{--bg:#0b0d12;--s1:#12151d;--s2:#1a1f2b;--bd:#262d3d;--tx:#e9ecf3;--mu:#8e97ab;"
          + "--ac:#5b8cff;--vr:#a371ff;--er:#ff5d6c;--wa:#f5a524}"
          + "*{box-sizing:border-box}"
          + "html{-webkit-text-size-adjust:100%}"
          + "body{margin:0;background:var(--bg);color:var(--tx);font:16px/1.45 'Segoe UI',Roboto,'Helvetica Neue',Arial,sans-serif}"
          + "a{color:inherit;text-decoration:none}"
          + "h1{font-size:22px;line-height:1.25;margin:4px 0 4px;font-weight:700}"
          + "h2{font-size:18px;margin:24px 0 10px;font-weight:700}"
          + ".in-browser .app-only{display:none!important}.in-app .browser-only{display:none!important}"
          + ".wrap{max-width:1560px;margin:0 auto;padding:0 24px 56px}"
          // Kopfzeile (bleibt beim Scrollen oben)
          + ".bar{background:#0b0d12;border-bottom:1px solid var(--bd)}"
          + ".bar-in{display:flex;flex-wrap:wrap;align-items:center;padding:6px 24px}"
          + ".bar-in>*{margin:3px 8px 3px 0}"
          + ".bar .btn{padding:0 12px;font-size:16px}"
          + ".brand{font-size:20px;font-weight:800;letter-spacing:.3px;margin-right:10px}.brand b{color:var(--ac)}"
          + ".search{display:flex;flex:1 1 440px;align-items:center;min-width:300px;margin-right:6px}"
          + ".search>*{margin-right:8px}.search>*:last-child{margin-right:0}"
          + "input[type=text]{flex:1;min-width:140px;height:34px;padding:0 12px;font-size:15px;color:var(--tx);"
          + "background:var(--s1);border:1px solid var(--bd);border-radius:8px}"
          + "select{height:34px;padding:0 8px;font-size:15px;color:var(--tx);background:var(--s1);border:1px solid var(--bd);border-radius:10px}"
          + ".btn{display:inline-block;height:34px;line-height:32px;padding:0 13px;font-size:15px;font-weight:600;color:var(--tx);"
          + "background:var(--s2);border:1px solid var(--bd);border-radius:8px;cursor:pointer;white-space:nowrap;text-align:center;font-family:inherit}"
          + ".btn.pri,.btn.on{background:var(--ac);border-color:var(--ac);color:#fff}"
          + ".btn.vr{background:rgba(163,113,255,.15);border-color:rgba(163,113,255,.55);color:#dccbff}"
          + ".btn.vr.on{background:var(--vr);border-color:var(--vr);color:#fff}"
          + ".btn.danger{color:#ffb8bf;border-color:rgba(255,93,108,.45)}"
          + ".btn.big{height:40px;line-height:38px;font-size:16px;padding:0 18px}.ib{width:34px;padding:0}.ic{width:18px;height:18px;vertical-align:-4px;fill:none;stroke:currentColor;stroke-width:2;stroke-linecap:round;stroke-linejoin:round}.ic.fill{fill:currentColor;stroke:none}.btn.starred{color:#ffcf4d}.sp{display:inline-block;width:14px}.chip.off{background:transparent;border-style:dashed;color:var(--mu);text-decoration:line-through}"
          + ".btn.dis{opacity:.4;pointer-events:none}"
          + ".sw{display:inline-block;position:relative;cursor:pointer;margin:0}"
          + ".sw input{position:absolute;left:0;top:0;width:100%;height:100%;margin:0;opacity:0;cursor:pointer}"
          + ".sw span{display:inline-block;height:34px;line-height:32px;padding:0 12px;border-radius:8px;border:1px solid var(--bd);"
          + "background:var(--s2);font-weight:600;font-size:15px}"
          + ".sw input:checked+span{background:var(--vr);border-color:var(--vr);color:#fff}"
          + ".sw input:focus+span{outline:3px solid #fff;outline-offset:2px}"
          // Portal-Tabs
          + ".tabs{display:flex;overflow-x:auto;padding:0 24px;white-space:nowrap}"
          + ".tab{flex:none;padding:9px 16px 8px;margin-right:2px;color:var(--mu);font-weight:600;font-size:16px;border-bottom:3px solid transparent}"
          + ".tab.on{color:var(--tx)}"
          // Filter-Pillen
          + ".chips{display:flex;flex-wrap:wrap;align-items:center;margin:8px 0 2px}"
          + ".chips>*{margin:0 6px 6px 0}"
          + ".lbl{color:var(--mu);font-size:12px;font-weight:700;text-transform:uppercase;letter-spacing:.9px;min-width:66px}"
          + ".chip{display:inline-block;height:30px;line-height:28px;padding:0 12px;font-size:14px;border-radius:15px;"
          + "border:1px solid var(--bd);background:var(--s1);color:var(--tx);white-space:nowrap}"
          + ".chip.on{background:var(--ac);border-color:var(--ac);color:#fff}"
          + ".chip.vr{border-color:rgba(163,113,255,.55);color:#dccbff}.chip.vr.on{background:var(--vr);border-color:var(--vr);color:#fff}"
          + ".chip.act{background:var(--s2)}.chip .x{opacity:.65;margin-left:9px}"
          + ".crumbs{color:var(--mu);font-size:15px;margin:14px 0 0}.crumbs a:hover{color:var(--tx)}.crumbs i{font-style:normal;margin:0 7px;opacity:.5}"
          + ".meta{color:var(--mu);font-size:15px}"
          // Raster
          + ".grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(250px,1fr));grid-gap:24px 18px;margin-top:12px}"
          + ".card{display:block;color:var(--tx)}"
          + ".th{position:relative;padding-top:56.25%;background:var(--s1);border-radius:12px;overflow:hidden;border:1px solid var(--bd)}"
          + ".th img{position:absolute;left:0;top:0;width:100%;height:100%;object-fit:cover}"
          + ".bdgs{position:absolute;left:8px;top:8px}"
          + ".bd{display:inline-block;margin-right:6px;padding:1px 8px;border-radius:6px;font-size:12px;font-weight:800;letter-spacing:.7px;"
          + "background:rgba(0,0,0,.68);color:#fff}.bd.vr{background:var(--vr)}"
          + ".dur{position:absolute;right:8px;bottom:8px;padding:1px 8px;border-radius:6px;font-size:13px;background:rgba(0,0,0,.78)}"
          + ".tt{margin-top:7px;font-size:15px;line-height:1.35;height:2.7em;overflow:hidden}"
          + ".mt{margin-top:2px;font-size:13px;color:var(--mu)}.dot{display:inline-block;width:8px;height:8px;border-radius:50%;margin-right:6px}"
          + ".card:focus,.site-main:focus{outline:none}.card:focus .th{outline:4px solid #fff;outline-offset:2px}"
          // Portal-Kacheln (Start)
          + ".sites{display:grid;grid-template-columns:repeat(auto-fill,minmax(300px,1fr));grid-gap:18px}"
          + ".site{background:var(--s1);border:1px solid var(--bd);border-top:4px solid var(--c);border-radius:14px;padding:18px 20px 12px}"
          + ".site-main{display:block;border-radius:8px}.site-main:focus{outline:3px solid #fff;outline-offset:4px}"
          + ".sn{display:block;font-size:23px;font-weight:800}.sd{display:block;font-size:14px;color:var(--mu);margin:4px 0 12px;height:1.4em;overflow:hidden}"
          + ".site-act .chip{margin-right:8px;margin-bottom:8px}"
          + ".pager{display:flex;justify-content:center;margin:30px 0 8px}.pager .btn{margin:0 8px}"
          + ".foot{color:var(--mu);font-size:14px;margin-top:26px;text-align:center}.foot a{text-decoration:underline}.foot .old{color:var(--wa)}"
          + ".note{background:var(--s1);border:1px solid var(--bd);border-left:4px solid var(--wa);padding:14px 18px;border-radius:10px;margin:14px 0}"
          + ".note.err{border-left-color:var(--er);color:#ffd5d9}"
          // Videoseite
          + ".player{position:relative;background:#000;border-radius:12px;overflow:hidden;margin-top:10px}"
          + "video{width:100%;max-height:72vh;display:block;background:#000}"
          + ".cta{position:absolute;left:0;top:0;right:0;bottom:0;z-index:5;background:rgba(0,0,0,.45);display:flex;align-items:center;justify-content:center;"
          + "font-size:30px;font-weight:800;color:#fff;text-align:center;padding:20px}"
          + ".cta span{display:inline-block;background:var(--vr);padding:22px 38px;border-radius:16px}"
          + ".cta:focus{outline:5px solid #fff;outline-offset:-5px}"
          + ".actions{margin:14px 0 4px}.actions>*{margin:0 10px 10px 0}"
          + ".qs{margin:8px 0}.qs>*{margin:0 8px 8px 0}.qs .lbl{display:inline-block}"
          + ".tags{margin:10px 0}.tags .chip{margin:0 8px 8px 0}"
          + ".hint{color:var(--mu);font-size:15px;margin-top:22px}"
          + ".card-fav{position:relative}.fav-edit{margin-top:6px;font-size:14px}"
          + "details>summary{cursor:pointer;color:var(--mu);padding:4px 0;list-style:none}details>summary::-webkit-details-marker{display:none}"
          + "details[open]>summary{color:var(--tx)}"
          + ".fav-edit form{display:flex;align-items:center;margin:6px 0}.fav-edit form>*{margin-right:6px}"
          + ".fav-edit input[type=text],.fav-edit select{height:38px;font-size:15px;min-width:0}"
          + ".fav-edit .btn{height:38px;line-height:36px;padding:0 12px;font-size:15px}"
          + "textarea{width:100%;min-height:110px;padding:10px;font-size:15px;color:var(--tx);background:var(--s1);border:1px solid var(--bd);border-radius:10px;font-family:inherit}"
          + ".star{font-size:22px;color:#ffcf4d}.btn.starred{background:rgba(255,207,77,.18);border-color:rgba(255,207,77,.6)}"
          + ".ph{position:absolute;left:0;top:0;width:100%;height:100%;display:flex;align-items:center;justify-content:center;font-size:44px;color:var(--mu)}"
          + "code{background:var(--s2);padding:1px 6px;border-radius:5px;font-size:.92em}"
          + "a:focus,button:focus,input:focus,select:focus,video:focus{outline:3px solid #fff;outline-offset:2px}"
          + "@media (max-width:900px){body{font-size:17px}.wrap{padding:0 14px 40px}.bar-in{padding:8px 14px 4px}.tabs{padding:0 14px}"
          + ".grid{grid-template-columns:repeat(auto-fill,minmax(200px,1fr));grid-gap:20px 14px}h1{font-size:24px}}";

    /** Steuerkreuz/Pfeiltasten/Laserpointer-Navigation. ES5 fuer Chromium 61. */
    private static final String NAV_JS =
            "(function(){"
          + "var isApp=navigator.userAgent.indexOf('GoTubeApp')>=0;"
          + "document.body.className=isApp?'in-app':'in-browser';"
          + "var S='a[href],button,input,select,textarea,summary,video';"
          + "function vis(e){var r=e.getBoundingClientRect();return r.width>0&&r.height>0;}"
          + "function inView(e){var r=e.getBoundingClientRect();return vis(e)&&r.top>=0&&r.bottom<=window.innerHeight;}"
          + "function go(e){if(!e)return;e.focus();try{e.scrollIntoView({block:'center'});}catch(x){e.scrollIntoView(false);}}"
          + "function first(){var P=['#vrfs','#vrb','#pb','.site-main','.card','.cats .chip','.chips .chip','.pager .btn','.btn'];"
          + " for(var j=0;j<P.length;j++){var l=document.querySelectorAll(P[j]);"
          + " for(var i=0;i<l.length;i++)if(vis(l[i])&&(j<3||inView(l[i]))){go(l[i]);return;}}}"
          + "function mv(d){var c=document.activeElement;"
          + " if(!c||c==document.body||!vis(c)){var o=document.activeElement;first();return document.activeElement!=o;}"
          + " var a=c.getBoundingClientRect(),l=document.querySelectorAll(S),b=null,bs=1e9;"
          + " var ay=(a.top+a.bottom)/2,ax=(a.left+a.right)/2;"
          + " for(var i=0;i<l.length;i++){var e=l[i];if(e==c||!vis(e))continue;"
          + "  var r=e.getBoundingClientRect(),m,x,ry=(r.top+r.bottom)/2,rx=(r.left+r.right)/2;"
          + "  if(d==37){if(r.right>a.left+4)continue;m=a.left-r.right;x=Math.abs(ry-ay);}"
          + "  else if(d==39){if(r.left<a.right-4)continue;m=r.left-a.right;x=Math.abs(ry-ay);}"
          + "  else if(d==38){if(r.bottom>a.top+4)continue;m=a.top-r.bottom;x=Math.abs(rx-ax);}"
          + "  else{if(r.top<a.bottom-4)continue;m=r.top-a.bottom;x=Math.abs(rx-ax);}"
          + "  var sc=m+x*(d==37||d==39?4:1.5);if(sc<bs){bs=sc;b=e;}}"
          + " if(b){go(b);return true;}"
          + " if(d==38||d==40){window.scrollBy(0,(d==40?1:-1)*window.innerHeight*0.6);return true;}"
          + " return false;}"
          + "document.addEventListener('keydown',function(ev){var k=ev.keyCode,t=document.activeElement,tg=t?t.tagName:'';"
          + " if(k==13&&tg=='VIDEO'){if(t.paused)t.play();else t.pause();ev.preventDefault();return;}"
          + " if(k<37||k>40)return;"
          + " if(tg=='INPUT'&&t.type=='text'&&(k==37||k==39))return;"
          + " if(tg=='VIDEO'&&(k==37||k==39)){try{t.currentTime+=(k==39?10:-10);}catch(x){}ev.preventDefault();return;}"
          + " if(mv(k))ev.preventDefault();},true);"
          + "window.gtSearch=function(){var q=document.querySelector('input[name=q]');if(q)go(q);};"
          + "window.gtPage=function(n){var p=document.querySelector(n>0?'[data-pg=next]':'[data-pg=prev]');if(p)p.click();};"
          + "window.gtBack=function(){if(history.length>1)history.back();else location.href='/tube';return false;};"
          + "window.vrFs=function(){var v=document.getElementById('v');if(!v)return true;"
          + " var c=document.getElementById('cta');if(c)c.style.display='none';"
          + " try{v.play();}catch(x){}"
          + " try{if(v.requestFullscreen)v.requestFullscreen();else if(v.webkitRequestFullscreen)v.webkitRequestFullscreen();"
          + " else if(v.webkitEnterFullscreen)v.webkitEnterFullscreen();}catch(x){}"
          + " return false;};"
          + "if(document.readyState=='loading')document.addEventListener('DOMContentLoaded',first);else first();"
          + "})();";

    private static String page(String title, String body) {
        return "<!DOCTYPE html><html lang='" + Lang.cur() + "'><head><meta charset='utf-8'>"
             + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
             + "<title>" + e(title) + "</title><style>" + CSS + "</style></head><body class='in-browser'>"
             + body + "<script>" + NAV_JS + "</script></body></html>";
    }

    private static String wrap(String inner) { return "<div class='wrap'>" + inner + "</div>"; }

    // ------------------------------------------------------------------ Bausteine
    /** Zentrale Listen-URL: behaelt alle uebergebenen Filter bei. */
    private static String listHref(String siteId, String q, int sec, int srt, String cat, String tag, boolean vr) {
        StringBuilder b = new StringBuilder("/tube/list?site=").append(enc(siteId));
        if (q != null && !q.isEmpty()) b.append("&q=").append(enc(q));
        if (tag != null && !tag.isEmpty()) b.append("&tag=").append(enc(tag));
        if (cat != null && !cat.isEmpty()) b.append("&cat=").append(enc(cat));
        if (sec >= 0) b.append("&sec=").append(sec);
        if (srt >= 0) b.append("&srt=").append(srt);
        if (vr) b.append("&vr=1");
        return b.toString();
    }

    private static String homeHref(boolean vr) { return vr ? "/tube?vr=1" : "/tube"; }

    private static String settingsHref(String curPath) {
        return "/tube/settings?next=" + enc(curPath != null && curPath.startsWith("/") ? curPath : "/tube");
    }

    /** Kopfzeile: Logo, Suche (mit VR-Schalter), Zurueck, Sprache, Einstellungen, Beenden + Portal-Tabs. */
    private static String ic(String path) {
        return "<svg class='ic' viewBox='0 0 24 24'>" + path + "</svg>";
    }

    private static final String IC_BACK = "<path d='M15 5l-7 7 7 7'/>";
    private static final String IC_HOME = "<path d='M3 11l9-8 9 8'/><path d='M5 10v10h5v-6h4v6h5V10'/>";
    private static final String IC_STAR = "<path d='M12 3l2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 17l-5.4 2.9 1-6.1L3.2 9.5l6.1-.9z'/>";
    private static final String IC_SET = "<circle cx='9' cy='7' r='2'/><path d='M3 7h4M11 7h10'/><circle cx='15' cy='17' r='2'/><path d='M3 17h10M17 17h4'/>";
    private static final String IC_POWER = "<path d='M12 3v9'/><path d='M6.3 6.8a8 8 0 1 0 11.4 0'/>";
    private static final String IC_VR = "<path d='M3 8h18v7a3 3 0 0 1-3 3h-3l-1.5-2h-3L9 18H6a3 3 0 0 1-3-3z'/>";
    private static final String IC_SEARCH = "<circle cx='11' cy='11' r='6'/><path d='M16 16l5 5'/>";

    /** Schlanke Kopfzeile in EINER Zeile (scrollt mit): Logo, Suche, Icons. Keine Portal-Leiste mehr – Portale ueber das Haus-Icon. */
    private static String header(String siteId, String q, boolean vr, String curPath) {
        String cur = curPath != null && curPath.startsWith("/") ? curPath : "/tube";
        String otherLang = Lang.en() ? "de" : "en";
        StringBuilder b = new StringBuilder("<header class='bar'><div class='bar-in'>");
        b.append("<a class='brand' href='").append(homeHref(vr)).append("'>Go<b>Tube</b></a>");
        b.append("<form class='search' action='/tube/search' method='get'>");
        b.append("<input type='text' name='q' placeholder='").append(e(L("search.ph"))).append("' value='").append(e(q)).append("'>");
        b.append("<select name='site'><option value='all'>").append(e(L("search.all"))).append("</option>");
        for (SiteTemplate t : SiteRegistry.all()) {
            if (t.search == null && t.vrSearch == null) continue;
            b.append("<option value='").append(e(t.id)).append("'").append(t.id.equals(siteId) ? " selected" : "")
             .append(">").append(e(t.name)).append("</option>");
        }
        b.append("</select>");
        b.append("<label class='sw'><input type='checkbox' name='vr' value='1'").append(vr ? " checked" : "")
         .append("><span>VR</span></label>");
        b.append("<button class='btn pri ib' title='").append(e(L("search.go"))).append("'>").append(ic(IC_SEARCH)).append("</button></form>");
        b.append("<a class='btn ib' title='").append(e(L("nav.back"))).append("' href='#' onclick='return gtBack()'>").append(ic(IC_BACK)).append("</a>");
        b.append("<a class='btn ib' title='").append(e(L("nav.home"))).append("' href='").append(homeHref(vr)).append("'>").append(ic(IC_HOME)).append("</a>");
        b.append("<a class='btn ib vr app-only' title='").append(e(L("nav.vrbrowser"))).append("' href='/tube/open-vr?path=").append(enc(cur)).append("'>").append(ic(IC_VR)).append("</a>");
        String o = Prefs.orient();
        String nextO = "straight".equals(o) ? "gay" : "gay".equals(o) ? "trans" : "straight";
        b.append("<a class='btn").append("straight".equals(o) ? "" : " pri").append("' title='").append(e(L("lbl.orient"))).append("' href='/tube/set?orient=").append(nextO)
         .append("&next=").append(enc(cur)).append("'>").append(e(L("orient." + o))).append("</a>");
        b.append("<a class='btn' title='").append(e(L("nav.fav"))).append("' href='/tube/fav'>").append(ic(IC_STAR).replace("class='ic'", "class='ic'"))
         .append(" ").append(Bookmarks.count()).append("</a>");
        b.append("<a class='btn' href='/tube/set?lang=").append(otherLang).append("&next=").append(enc(cur)).append("'>")
         .append(otherLang.toUpperCase(Locale.ROOT)).append("</a>");
        b.append("<a class='btn ib' title='").append(e(L("nav.settings"))).append("' href='").append(settingsHref(cur)).append("'>").append(ic(IC_SET)).append("</a>");
        b.append("<a class='btn ib danger' title='").append(e(L("nav.quit"))).append("' href='/tube/quit'>").append(ic(IC_POWER)).append("</a>");
        return b.append("</div></header>").toString();
    }

    private static String crumbs(SiteTemplate t, boolean vr, String last) {
        StringBuilder b = new StringBuilder("<div class='crumbs'><a href='").append(homeHref(vr)).append("'>")
                .append(e(L("nav.home"))).append("</a>");
        if (t != null) {
            b.append("<i>›</i><a href='").append(listHref(t.id, null, -1, -1, null, null, vr)).append("'>")
             .append(e(t.name)).append("</a>");
        }
        if (last != null && !last.isEmpty()) b.append("<i>›</i>").append(e(last));
        return b.append("</div>").toString();
    }

    // ------------------------------------------------------------------ Seiten
    public static String ageGate(String next) {
        return page("GoTube – 18+", wrap("<div style='max-width:760px;margin:70px auto;text-align:center'>"
                + "<h1>" + e(L("age.title")) + "</h1>"
                + "<p class='meta' style='font-size:18px'>" + e(L("age.text1")) + "</p>"
                + "<p class='meta' style='font-size:18px'>" + e(L("age.text2")) + "</p>"
                + "<p style='margin-top:32px'><a class='btn big pri' href='/tube/ok?next=" + enc(next) + "'>" + e(L("age.ok")) + "</a> "
                + "<a class='btn big' href='/tube/quit'>" + e(L("nav.quit")) + "</a></p>"
                + "<p style='margin-top:26px'><a class='btn' href='/tube/set?lang=" + (Lang.en() ? "de" : "en") + "&next=" + enc(next) + "'>"
                + (Lang.en() ? "Deutsch" : "English") + "</a></p></div>"));
    }

    public static String quitDone() {
        return page("GoTube", wrap("<div style='max-width:680px;margin:90px auto;text-align:center'>"
                + "<h1>" + e(L("quit.title")) + "</h1>"
                + "<p class='meta' style='font-size:18px'>" + e(L("quit.text")) + "</p>"
                + "<p style='margin-top:24px'>" + e(L("quit.close")) + "</p></div>"));
    }

    public static String settings(String next, int cacheFiles) {
        String nx = next != null && next.startsWith("/") ? next : "/tube";
        boolean auto = Prefs.autoVr();
        StringBuilder b = new StringBuilder(header(null, "", false, nx));
        b.append("<div class='wrap'>").append(crumbs(null, false, L("nav.settings")));
        b.append("<h1>").append(e(L("nav.settings"))).append("</h1>");

        b.append("<h2>").append(e(L("set.lang"))).append("</h2><div class='chips'>")
         .append("<a class='chip").append(!Lang.en() ? " on" : "").append("' href='/tube/set?lang=de&next=").append(enc("/tube/settings?next=" + nx)).append("'>Deutsch</a>")
         .append("<a class='chip").append(Lang.en() ? " on" : "").append("' href='/tube/set?lang=en&next=").append(enc("/tube/settings?next=" + nx)).append("'>English</a></div>");

        b.append("<h2>").append(e(L("set.auto"))).append("</h2><p class='meta'>").append(e(L("set.auto.text"))).append("</p><div class='chips'>")
         .append("<a class='chip").append(!auto ? " on" : "").append("' href='/tube/set?autovr=0&next=").append(enc("/tube/settings?next=" + nx)).append("'>").append(e(L("set.off"))).append("</a>")
         .append("<a class='chip vr").append(auto ? " on" : "").append("' href='/tube/set?autovr=1&next=").append(enc("/tube/settings?next=" + nx)).append("'>").append(e(L("set.on"))).append("</a></div>");

        String sn = enc("/tube/settings?next=" + nx);
        b.append("<h2>").append(e(L("set.orient"))).append("</h2><p class='meta'>").append(e(L("set.orient.text"))).append("</p><div class='chips'>");
        for (String ov : new String[]{"straight", "gay", "trans"}) {
            b.append("<a class='chip").append(ov.equals(Prefs.orient()) ? " on" : "").append("' href='/tube/set?orient=").append(ov).append("&next=").append(sn).append("'>").append(e(L("orient." + ov))).append("</a>");
        }
        b.append("</div>");
        b.append("<h2>").append(e(L("set.fmt"))).append("</h2><p class='meta'>").append(e(L("set.fmt.text"))).append("</p><div class='chips'>");
        for (String fv : new String[]{"mp4", "both", "hls"}) {
            b.append("<a class='chip").append(fv.equals(Prefs.fmt()) ? " on" : "").append("' href='/tube/set?fmt=").append(fv).append("&next=").append(sn).append("'>").append(e(L("fmt." + fv))).append("</a>");
        }
        b.append("</div>");
        b.append("<h2>").append(e(L("set.q"))).append("</h2><p class='meta'>").append(e(L("set.q.text"))).append("</p><div class='chips'>");
        for (int qv : TubeEngine.BUCKETS) {
            boolean off = Prefs.qHidden().contains(qv);
            b.append("<a class='chip").append(off ? " off" : " on").append("' href='/tube/set?qtoggle=").append(qv).append("&next=").append(sn).append("'>")
             .append(qv == 2160 ? "4K" : qv + "p").append("</a>");
        }
        b.append("</div>");
        b.append("<h2>").append(e(L("set.cache"))).append("</h2><p class='meta'>").append(e(Lang.f("set.cache.text", cacheFiles))).append("</p><div class='chips'>")
         .append("<a class='chip' href='/tube/set?clear=1&next=").append(enc("/tube/settings?next=" + nx)).append("'>").append(e(L("set.cache.clear"))).append("</a></div>");

        b.append("<p class='hint'>").append(e(L("set.templates"))).append(" <code>/sdcard/Android/data/de.gobrowser.lite/files/sites/</code></p>");
        b.append("<p style='margin-top:26px'><a class='btn big' href='").append(e(nx)).append("'>◀ ").append(e(L("nav.back"))).append("</a></p></div>");
        return page("GoTube – " + L("nav.settings"), b.toString());
    }

    /** Stern-Knopf: Lesezeichen setzen/entfernen. url = Original-Adresse, app = interne Seite ("" = keine). */
    private static String starBtn(String url, String title, String thumb, String app, String next) {
        boolean on = Bookmarks.findByUrl(url) != null;
        return "<a class='btn" + (on ? " starred" : "") + "' href='/tube/fav/add?url=" + enc(url) + "&title=" + enc(title)
             + "&thumb=" + enc(thumb) + "&app=" + enc(app) + "&next=" + enc(next) + "'>"
             + "<svg class='ic" + (on ? " fill" : "") + "' viewBox='0 0 24 24'>" + IC_STAR + "</svg> " + e(L(on ? "fav.saved" : "fav.save")) + "</a>";
    }

    private static String favHref(Bookmarks.Item it) {
        if (it.app != null && !it.app.isEmpty()) return it.app;
        SiteTemplate k = SiteRegistry.forVideoUrl(it.url);
        if (k != null) return "/tube/v?site=" + enc(k.id) + "&url=" + enc(it.url);
        return PageRewriter.page(it.url);
    }

    public static String favorites(String folder, String msg) {
        List<Bookmarks.Item> all = Bookmarks.items();
        List<String> folders = Bookmarks.folders();
        boolean none = "__none".equals(folder);
        boolean hasF = folder != null && !folder.isEmpty() && !none;
        String back = "/tube/fav" + (folder != null && !folder.isEmpty() ? "?f=" + enc(folder) : "");
        StringBuilder b = new StringBuilder(header(null, "", false, back));
        b.append("<div class='wrap'>").append(crumbs(null, false, L("nav.fav")));
        b.append("<h1><span class='star'>★</span> ").append(e(L("nav.fav"))).append(" <span class='meta'>").append(all.size()).append("</span></h1>");
        if (msg != null && !msg.isEmpty()) b.append("<div class='note'>").append(e(msg)).append("</div>");

        int noFolder = 0;
        for (Bookmarks.Item it : all) if (it.folder.isEmpty()) noFolder++;
        b.append("<div class='chips'><span class='lbl'>").append(e(L("fav.folders"))).append("</span>")
         .append("<a class='chip").append(!hasF && !none ? " on" : "").append("' href='/tube/fav'>").append(e(L("fav.all"))).append("</a>")
         .append("<a class='chip").append(none ? " on" : "").append("' href='/tube/fav?f=__none'>").append(e(L("fav.nofolder"))).append(" (").append(noFolder).append(")</a>");
        for (String f : folders) {
            int n = 0;
            for (Bookmarks.Item it : all) if (it.folder.equals(f)) n++;
            b.append("<a class='chip").append(hasF && f.equals(folder) ? " on" : "").append("' href='/tube/fav?f=").append(enc(f)).append("'>📁 ")
             .append(e(f)).append(" (").append(n).append(")</a>");
        }
        b.append("</div>");

        b.append("<form class='search' style='margin:6px 0 4px' action='/tube/fav/do' method='get'><input type='hidden' name='op' value='addfolder'>")
         .append("<input type='hidden' name='next' value='").append(e(back)).append("'>")
         .append("<input type='text' name='name' placeholder='").append(e(L("fav.newfolder"))).append("'><button class='btn'>").append(e(L("fav.create"))).append("</button></form>");
        if (hasF) {
            b.append("<form class='search' style='margin:6px 0 4px' action='/tube/fav/do' method='get'><input type='hidden' name='op' value='renamefolder'>")
             .append("<input type='hidden' name='old' value='").append(e(folder)).append("'><input type='hidden' name='next' value='/tube/fav'>")
             .append("<input type='text' name='name' value='").append(e(folder)).append("'><button class='btn'>").append(e(L("fav.rename"))).append("</button>")
             .append("<a class='btn danger' href='/tube/fav/do?op=delfolder&old=").append(enc(folder)).append("&next=").append(enc("/tube/fav")).append("'>")
             .append(e(L("fav.delfolder"))).append("</a></form>");
        }

        int shown = 0;
        b.append("<div class='grid'>");
        for (Bookmarks.Item it : all) {
            if (hasF && !it.folder.equals(folder)) continue;
            if (none && !it.folder.isEmpty()) continue;
            shown++;
            String href = favHref(it);
            b.append("<div class='card-fav'><a class='card' href='").append(e(href)).append("'><div class='th'>");
            if (it.thumb != null && !it.thumb.isEmpty()) b.append("<img loading='lazy' src='").append(e(PageRewriter.raw(it.thumb, it.url))).append("' alt=''>");
            else b.append("<div class='ph'>★</div>");
            b.append("</div><div class='tt'>").append(e(it.title)).append("</div>");
            b.append("<div class='mt'>").append(e(hostOf(it.url))).append(it.folder.isEmpty() ? "" : " · 📁 " + e(it.folder)).append("</div></a>");
            b.append("<details class='fav-edit'><summary>⋯ ").append(e(L("fav.edit"))).append("</summary>");
            b.append("<form action='/tube/fav/do' method='get'><input type='hidden' name='op' value='rename'><input type='hidden' name='id' value='").append(e(it.id))
             .append("'><input type='hidden' name='next' value='").append(e(back)).append("'><input type='text' name='name' value='").append(e(it.title))
             .append("'><button class='btn'>").append(e(L("fav.rename"))).append("</button></form>");
            b.append("<form action='/tube/fav/do' method='get'><input type='hidden' name='op' value='move'><input type='hidden' name='id' value='").append(e(it.id))
             .append("'><input type='hidden' name='next' value='").append(e(back)).append("'><select name='folder'><option value=''>").append(e(L("fav.nofolder"))).append("</option>");
            for (String f : folders) b.append("<option value='").append(e(f)).append("'").append(f.equals(it.folder) ? " selected" : "").append(">").append(e(f)).append("</option>");
            b.append("</select><button class='btn'>").append(e(L("fav.move"))).append("</button></form>");
            b.append("<a class='btn danger' href='/tube/fav/do?op=del&id=").append(enc(it.id)).append("&next=").append(enc(back)).append("'>").append(e(L("fav.delete"))).append("</a>");
            b.append("</details></div>");
        }
        b.append("</div>");
        if (shown == 0) b.append("<div class='note'>").append(e(L(all.isEmpty() ? "fav.empty" : "fav.emptyfolder"))).append("</div>");

        b.append("<h2>").append(e(L("fav.exchange"))).append("</h2>");
        b.append("<p class='meta'>").append(e(Lang.f("fav.exchange.text", Bookmarks.exportableCount()))).append("</p>");
        b.append("<div class='actions'>")
         .append("<a class='btn pri' href='/tube/fav/export'>").append(e(L("fav.export"))).append("</a>")
         .append("<a class='btn' href='/tube/fav/do?op=exportfile&next=").append(enc(back)).append("'>").append(e(L("fav.exportfile"))).append("</a>")
         .append("<a class='btn' href='/tube/fav/do?op=importfile&next=").append(enc(back)).append("'>").append(e(L("fav.importfile"))).append("</a></div>");
        b.append("<p class='hint'>").append(e(L("fav.importfile.text"))).append(" <code>/sdcard/Android/data/de.gobrowser.lite/files/bookmarks/</code></p>");
        b.append("<h2>").append(e(L("fav.import"))).append("</h2>");
        b.append("<p class='meta'>").append(e(L("fav.import.text"))).append("</p>");
        b.append("<p class='browser-only'><input type='file' id='bmf' accept='.html,.htm,text/html' onchange='gtRead(this)'></p>");
        b.append("<textarea id='bmt' placeholder='&lt;DL&gt;&lt;DT&gt;&lt;A HREF=&quot;https://...&quot;&gt;'></textarea>");
        b.append("<p><a class='btn pri' href='#' onclick='return gtImport()'>").append(e(L("fav.importgo"))).append("</a></p>");
        b.append("<script>function gtRead(i){var f=i.files&&i.files[0];if(!f)return;var r=new FileReader();r.onload=function(){document.getElementById('bmt').value=r.result;};r.readAsText(f);}"
               + "function gtImport(){var t=document.getElementById('bmt').value;if(!t)return false;var x=new XMLHttpRequest();"
               + "x.open('POST','/tube/fav/import');x.onload=function(){location.href='/tube/fav?m='+encodeURIComponent(x.responseText);};"
               + "x.onerror=function(){alert('Import failed');};x.send(t);return false;}</script>");
        b.append("<p style='margin-top:26px'><a class='btn big' href='/tube'>◀ ").append(e(L("nav.home"))).append("</a></p></div>");
        return page("GoTube – " + L("nav.fav"), b.toString());
    }

    private static String hostOf(String url) {
        try {
            String h = java.net.URI.create(url).getHost();
            return h == null ? "" : h.startsWith("www.") ? h.substring(4) : h;
        } catch (Exception e) {
            return "";
        }
    }

    public static String home() { return home(false); }

    public static String home(boolean vrOnly) {
        StringBuilder b = new StringBuilder(header(null, "", vrOnly, homeHref(vrOnly)));
        b.append("<div class='wrap'>").append(Network.banner());
        b.append("<h1 style='margin-top:22px'>").append(e(L("home.title"))).append("</h1>");
        b.append("<div class='chips'><span class='lbl'>").append(e(L("lbl.mode"))).append("</span>")
         .append("<a class='chip").append(!vrOnly ? " on" : "").append("' href='/tube'>").append(e(L("mode.all"))).append("</a>")
         .append("<a class='chip vr").append(vrOnly ? " on" : "").append("' href='/tube?vr=1'>").append(e(L("mode.vr"))).append("</a></div>");
        b.append("<div class='chips'><span class='lbl'>").append(e(L("lbl.orient"))).append("</span>");
        for (String ov : new String[]{"straight", "gay", "trans"}) {
            b.append("<a class='chip").append(ov.equals(Prefs.orient()) ? " on" : "").append("' href='/tube/set?orient=").append(ov)
             .append("&next=").append(enc(homeHref(vrOnly))).append("'>").append(e(L("orient." + ov))).append("</a>");
        }
        b.append("</div><div class='sites'>");
        for (SiteTemplate t : SiteRegistry.all()) {
            String sub = t.note.isEmpty() ? L("home.latest") : t.note;
            b.append("<div class='site' style='--c:").append(e(t.color)).append("'>")
             .append("<a class='site-main' href='").append(listHref(t.id, null, -1, -1, null, null, vrOnly)).append("'>")
             .append("<span class='sn'>").append(e(t.name)).append("</span><span class='sd'>").append(e(sub)).append("</span></a>")
             .append("<div class='site-act'>")
             .append("<a class='chip' href='").append(listHref(t.id, null, -1, -1, null, null, false)).append("'>").append(e(L("chip.latest"))).append("</a>");
            if (t.hasVr()) {
                b.append("<a class='chip vr' href='").append(listHref(t.id, null, -1, -1, null, null, true)).append("'>VR</a>");
            }
            if (!t.categories.isEmpty()) {
                b.append("<a class='chip' href='/tube/cats?site=").append(enc(t.id)).append(vrOnly ? "&vr=1" : "").append("'>")
                 .append(e(L("chip.cats"))).append("</a>");
            }
            b.append("</div></div>");
        }
        b.append("</div><p class='hint'>").append(e(Lang.f("home.hint", SiteRegistry.size()))).append("</p></div>");
        return page("GoTube", b.toString());
    }

    static String card(SiteTemplate t, TubeEngine.Item it, boolean vrOnly) {
        StringBuilder b = new StringBuilder();
        b.append("<a class='card' href='/tube/v?site=").append(enc(t.id)).append("&url=").append(enc(it.url))
         .append(vrOnly ? "&vr=1" : "").append("'>");
        b.append("<div class='th'>");
        if (it.thumb != null) b.append("<img loading='lazy' src='").append(e(PageRewriter.raw(it.thumb, it.url))).append("' alt=''>");
        if (it.vr || it.hd) {
            b.append("<div class='bdgs'>");
            if (it.vr) b.append("<span class='bd vr'>VR</span>");
            if (it.hd) b.append("<span class='bd'>HD</span>");
            b.append("</div>");
        }
        if (!it.duration.isEmpty()) b.append("<span class='dur'>").append(e(it.duration)).append("</span>");
        b.append("</div><div class='tt'>").append(e(it.title)).append("</div>");
        b.append("<div class='mt'><span class='dot' style='background:").append(e(t.color)).append("'></span>").append(e(t.name)).append("</div></a>");
        return b.toString();
    }

    public static String list(SiteTemplate t, String q, int page, TubeEngine.ListResult res) {
        return list(t, q, page, -1, -1, null, null, false, res);
    }

    /** Alte Signatur (ohne Sortierung) - bleibt fuer den PC-Test erhalten. */
    public static String list(SiteTemplate t, String q, int page, int sec, String cat, String tag, boolean vrOnly, TubeEngine.ListResult res) {
        return list(t, q, page, sec, -1, cat, tag, vrOnly, res);
    }

    /** Filterzeile (aktive Filter als Pillen mit X) + "Modus" + "Stoebern" + ggf. "Sortierung". */
    private static String filters(SiteTemplate t, String q, int sec, int srt, String cat, String tag, boolean vr) {
        boolean search = q != null && !q.isEmpty();
        boolean hasTag = !search && tag != null && !tag.isEmpty();
        boolean hasCat = !search && !hasTag && cat != null && !cat.isEmpty();
        boolean orientOn = !t.orientWord().isEmpty();
        if (orientOn) sec = -1;
        boolean hasSec = !search && !hasTag && !hasCat && sec >= 0 && sec < t.sections.size();
        boolean sortOk = search && srt >= 0 && srt < t.sorts.size();
        String id = t.id;
        StringBuilder b = new StringBuilder();

        // 1) aktive Filter
        if (search || hasTag || hasCat || hasSec || vr || sortOk) {
            b.append("<div class='chips'><span class='lbl'>").append(e(L("lbl.active"))).append("</span>");
            if (search) b.append("<a class='chip act' href='").append(listHref(id, null, -1, -1, null, null, vr)).append("'>„")
                    .append(e(q)).append("“<span class='x'>✕</span></a>");
            if (hasTag) b.append("<a class='chip act' href='").append(listHref(id, null, -1, -1, null, null, vr)).append("'>#")
                    .append(e(SiteTemplate.prettyName(tag))).append("<span class='x'>✕</span></a>");
            if (hasCat) b.append("<a class='chip act' href='").append(listHref(id, null, -1, -1, null, null, vr)).append("'>")
                    .append(e(t.categoryName(cat))).append("<span class='x'>✕</span></a>");
            if (hasSec) b.append("<a class='chip act' href='").append(listHref(id, null, -1, -1, null, null, vr)).append("'>")
                    .append(e(t.secName(t.sections.get(sec)))).append("<span class='x'>✕</span></a>");
            if (sortOk) b.append("<a class='chip act' href='").append(listHref(id, q, -1, -1, null, null, vr)).append("'>")
                    .append(e(L("sort." + t.sorts.get(srt).key))).append("<span class='x'>✕</span></a>");
            if (vr) b.append("<a class='chip vr act' href='").append(listHref(id, q, sec, srt, cat, tag, false)).append("'>VR<span class='x'>✕</span></a>");
            b.append("</div>");
        }

        // 2) Modus (VR-Schalter behaelt Suche, Tag, Kategorie, Rubrik, Sortierung)
        if (t.hasVr()) {
            b.append("<div class='chips'><span class='lbl'>").append(e(L("lbl.mode"))).append("</span>")
             .append("<a class='chip").append(!vr ? " on" : "").append("' href='")
             .append(listHref(id, q, sec, srt, cat, tag, false)).append("'>").append(e(L("mode.all"))).append("</a>")
             .append("<a class='chip vr").append(vr ? " on" : "").append("' href='")
             .append(listHref(id, q, sec, srt, cat, tag, true)).append("'>").append(e(L("mode.vr"))).append("</a></div>");
        }

        // 3) Stoebern (jeder Eintrag startet einen neuen Kontext, VR bleibt erhalten)
        boolean plain = !search && !hasTag && !hasCat && !hasSec;
        b.append("<div class='chips'><span class='lbl'>").append(e(L("lbl.browse"))).append("</span>")
         .append("<a class='chip").append(plain ? " on" : "").append("' href='").append(listHref(id, null, -1, -1, null, null, vr)).append("'>")
         .append(e(L("chip.latest"))).append("</a>");
        for (int i = 0; i < (orientOn ? 0 : t.sections.size()); i++) {
            b.append("<a class='chip").append(hasSec && i == sec ? " on" : "").append("' href='")
             .append(listHref(id, null, i, -1, null, null, vr)).append("'>").append(e(t.secName(t.sections.get(i)))).append("</a>");
        }
        if (!t.categories.isEmpty()) {
            b.append("<a class='chip").append(hasCat ? " on" : "").append("' href='/tube/cats?site=").append(enc(id)).append(vr ? "&vr=1" : "")
             .append("'>☰ ").append(e(L("chip.cats"))).append(hasCat ? ": " + e(t.categoryName(cat)) : "").append("</a>");
        }
        b.append("</div>");

        // 4) Sortierung der Suchergebnisse (nur wenn die Vorlage Sortierungen kennt)
        if (search && !t.sorts.isEmpty()) {
            b.append("<div class='chips'><span class='lbl'>").append(e(L("lbl.sort"))).append("</span>")
             .append("<a class='chip").append(!sortOk ? " on" : "").append("' href='").append(listHref(id, q, -1, -1, null, null, vr)).append("'>")
             .append(e(L("sort.rel"))).append("</a>");
            for (int i = 0; i < t.sorts.size(); i++) {
                b.append("<a class='chip").append(sortOk && i == srt ? " on" : "").append("' href='")
                 .append(listHref(id, q, -1, i, null, null, vr)).append("'>").append(e(L("sort." + t.sorts.get(i).key))).append("</a>");
            }
            b.append("</div>");
        }
        return b.toString();
    }

    public static String categories(SiteTemplate t, boolean vrOnly) {
        String cur = "/tube/cats?site=" + enc(t.id) + (vrOnly ? "&vr=1" : "");
        StringBuilder b = new StringBuilder(header(t.id, null, vrOnly, cur));
        b.append("<div class='wrap'>").append(crumbs(t, vrOnly, L("chip.cats")));
        b.append("<h1>").append(e(t.name)).append(" · ").append(e(vrOnly ? L("cats.vr") : L("chip.cats")))
         .append(" <span class='meta'>").append(t.categories.size()).append("</span></h1>");
        b.append("<div class='chips'><span class='lbl'>").append(e(L("lbl.mode"))).append("</span>")
         .append("<a class='chip").append(!vrOnly ? " on" : "").append("' href='/tube/cats?site=").append(enc(t.id)).append("'>").append(e(L("mode.all"))).append("</a>")
         .append("<a class='chip vr").append(vrOnly ? " on" : "").append("' href='/tube/cats?site=").append(enc(t.id)).append("&vr=1'>").append(e(L("mode.vr"))).append("</a></div>");
        b.append("<div class='chips cats' style='margin-top:18px'>");
        for (String[] c : t.categories) {
            b.append("<a class='chip' href='").append(listHref(t.id, null, -1, -1, c[0], null, vrOnly)).append("'>").append(e(c[1])).append("</a>");
        }
        return page(t.name + " – " + L("chip.cats"), b.append("</div></div>").toString());
    }

    private static String stamp(long ms) {
        return new java.text.SimpleDateFormat("dd.MM. HH:mm", Locale.ROOT).format(new java.util.Date(ms));
    }

    private static String ago(long ms) {
        long min = Math.max(0L, (System.currentTimeMillis() - ms) / 60000L);
        if (min < 1) return L("ago.now");
        if (min < 60) return Lang.f("ago.min", min);
        long h = min / 60;
        if (h < 48) return Lang.f("ago.h", h);
        return Lang.f("ago.d", h / 24);
    }

    public static String list(SiteTemplate t, String q, int page, int sec, int srt, String cat, String tag, boolean vrOnly, TubeEngine.ListResult res) {
        boolean search = q != null && !q.isEmpty();
        boolean hasTag = !search && tag != null && !tag.isEmpty();
        boolean hasCat = !search && !hasTag && cat != null && !cat.isEmpty();
        SiteTemplate.Section s = search || hasCat || hasTag || !t.orientWord().isEmpty() ? null : t.section(sec);

        String what = search ? "„" + q + "“"
                : hasTag ? "#" + SiteTemplate.prettyName(tag)
                : hasCat ? t.categoryName(cat)
                : s != null ? t.secName(s)
                : vrOnly ? L("what.vr") : L("what.latest");

        String filter = (search ? "&q=" + enc(q) : "")
                + (hasTag ? "&tag=" + enc(tag) : "")
                + (hasCat ? "&cat=" + enc(cat) : "")
                + (s != null ? "&sec=" + sec : "")
                + (search && srt >= 0 ? "&srt=" + srt : "")
                + (vrOnly ? "&vr=1" : "");
        String base = "/tube/list?site=" + enc(t.id) + filter;
        String cur = base + (page != t.pageStart ? "&page=" + page : "");

        StringBuilder b = new StringBuilder(header(t.id, q, vrOnly, cur));
        b.append("<div class='wrap'>").append(crumbs(t, vrOnly, what));
        b.append("<h1>").append(e(t.name)).append(" · ").append(e(what))
         .append(" <span class='meta'>").append(e(L("page"))).append(' ').append(page - t.pageStart + 1).append("</span></h1>");
        if (res.url != null) {
            b.append("<p>").append(starBtn(res.url, t.name + " \u00B7 " + what, "", cur, cur)).append("</p>");
        }
        b.append(filters(t, q, sec, srt, cat, tag, vrOnly));
        if (res.error != null) b.append(Network.banner()).append("<div class='note err'>").append(e(res.error)).append("</div>");
        b.append("<div class='grid'>");
        for (TubeEngine.Item it : res.items) b.append(card(t, it, vrOnly));
        b.append("</div>");
        b.append("<div class='pager'>");
        if (page > t.pageStart) b.append("<a class='btn' data-pg='prev' href='").append(base).append("&page=").append(page - 1).append("'>◀ ")
                .append(e(L("pager.prev"))).append("</a>");
        if (!res.items.isEmpty()) b.append("<a class='btn pri' data-pg='next' href='").append(base).append("&page=").append(page + 1).append("'>")
                .append(e(L("pager.next"))).append(" ▶</a>");
        b.append("</div>");

        b.append("<p class='foot'>");
        if (res.created > 0 && res.error == null) {
            boolean old = System.currentTimeMillis() - res.created > 24L * 3600L * 1000L;
            b.append("<span").append(old ? " class='old'" : "").append(">").append(e(L("foot.asof"))).append(' ').append(stamp(res.created))
             .append(" (").append(e(ago(res.created))).append(res.fromCache ? ", " + e(L("foot.cached")) : "").append(")</span> · ");
        }
        b.append("<a href='").append(cur).append("&refresh=1'>↻ ").append(e(L("foot.refresh"))).append("</a> · ")
         .append("<a href='/tube/m3u?site=").append(enc(t.id)).append(filter).append("&page=").append(page).append("'>").append(e(L("foot.m3u"))).append("</a> · ")
         .append("<a href='").append(e(PageRewriter.page(res.url))).append("'>").append(e(L("foot.orig"))).append("</a></p></div>");
        return page(t.name, b.toString());
    }

    public static String searchAll(String q, boolean vrOnly, Map<SiteTemplate, TubeEngine.ListResult> results) {
        String cur = "/tube/search?site=all&q=" + enc(q) + (vrOnly ? "&vr=1" : "");
        StringBuilder b = new StringBuilder(header("all", q, vrOnly, cur));
        b.append("<div class='wrap'>").append(crumbs(null, vrOnly, L("search.all") + ": „" + q + "“"));
        b.append("<h1>").append(e(Lang.f(vrOnly ? "searchall.vr" : "searchall", q))).append("</h1>");
        b.append("<div class='chips'><span class='lbl'>").append(e(L("lbl.mode"))).append("</span>")
         .append("<a class='chip").append(!vrOnly ? " on" : "").append("' href='/tube/search?site=all&q=").append(enc(q)).append("'>").append(e(L("mode.all"))).append("</a>")
         .append("<a class='chip vr").append(vrOnly ? " on" : "").append("' href='/tube/search?site=all&q=").append(enc(q)).append("&vr=1'>").append(e(L("mode.vr"))).append("</a></div>");
        for (Map.Entry<SiteTemplate, TubeEngine.ListResult> en : results.entrySet()) {
            SiteTemplate t = en.getKey();
            TubeEngine.ListResult r = en.getValue();
            b.append("<h2><span class='dot' style='background:").append(e(t.color)).append("'></span>").append(e(t.name))
             .append(" <a class='chip' style='margin-left:12px' href='").append(listHref(t.id, q, -1, -1, null, null, vrOnly)).append("'>")
             .append(e(L("search.allhits"))).append(" ▶</a></h2>");
            if (r == null) { b.append("<div class='note err'>").append(e(L("err.timeout"))).append("</div>"); continue; }
            if (r.error != null && r.items.isEmpty()) { b.append("<div class='note err'>").append(e(r.error)).append("</div>"); continue; }
            b.append("<div class='grid'>");
            int n = 0;
            for (TubeEngine.Item it : r.items) { if (n++ >= 8) break; b.append(card(t, it, vrOnly)); }
            b.append("</div>");
        }
        return page(L("search.title") + ": " + q, b.append("</div>").toString());
    }

    private static boolean hasMp4(List<TubeEngine.Source> sources) {
        for (TubeEngine.Source s : sources) if (!s.hls) return true;
        return false;
    }

    public static String video(SiteTemplate t, TubeEngine.VideoInfo v, int sel, boolean vrOnly) {
        int maxH = v.vr || vrOnly ? 2160 : 1080;
        int curIdx = pickIndex(v.sources, sel, maxH);
        String curPath = "/tube/v?site=" + enc(t.id) + "&url=" + enc(v.pageUrl)
                + (curIdx >= 0 ? "&s=" + curIdx : "") + (vrOnly ? "&vr=1" : "");

        StringBuilder b = new StringBuilder(header(t.id, "", vrOnly, curPath));
        b.append("<div class='wrap'>").append(crumbs(t, vrOnly, v.title));
        b.append("<h1>").append(e(v.title)).append(v.vr ? " <span class='bd vr' style='vertical-align:middle'>VR</span>" : "").append("</h1>");
        if (v.error != null && v.sources.isEmpty()) {
            b.append(Network.banner()).append("<div class='note err'>").append(e(v.error)).append("</div><p><a class='btn' href='")
             .append(e(PageRewriter.page(v.pageUrl))).append("'>").append(e(L("video.turbo"))).append("</a></p>");
        } else {
            TubeEngine.Source cur = v.sources.get(curIdx);
            boolean mp4Exists = hasMp4(v.sources);
            String src = PageRewriter.raw(cur.url, v.pageUrl);
            String vrWatchPath = "/tube/vr?site=" + enc(t.id) + "&url=" + enc(v.pageUrl) + "&s=" + curIdx;

            // HLS kann der Oculus Browser nicht: ohne MP4-Variante gibt es dort kein Abspielen
            if (cur.hls) {
                b.append("<div class='note browser-only'>").append(e(L("hls.note"))).append("</div>");
            }

            b.append("<div class='actions'>");
            b.append("<a id='vrb' class='btn big vr app-only' href='/tube/open-vr?path=").append(enc(vrWatchPath)).append("'>")
             .append(e(L("video.vrplayer"))).append("</a>");
            b.append("<a id='pb' class='btn big pri app-only' href='").append(e(src)).append("'>▶ ").append(e(L("video.inapp"))).append("</a>");
            b.append("<a id='extb' class='btn app-only' href='/tube/ext?src=").append(enc(src)).append("&hls=").append(cur.hls ? "1" : "0")
             .append("'>").append(e(L("video.ext"))).append("</a>");
            b.append("<a id='vrfs' class='btn big vr browser-only' href='#' onclick='return vrFs()'>").append(e(L("video.vrfs"))).append("</a>");
            b.append("<a class='btn browser-only' href='").append(vrWatchPath).append("'>").append(e(L("video.cinema"))).append("</a>");
            b.append("</div>");

            b.append("<div class='player'><video id='v' controls preload='metadata' playsinline");
            if (v.poster != null) b.append(" poster='").append(e(PageRewriter.raw(v.poster, v.pageUrl))).append("'");
            b.append(" src='").append(e(src)).append("'></video></div>");

            b.append("<div class='qs'><span class='lbl'>").append(e(L("video.quality"))).append("</span>");
            for (int i = 0; i < v.sources.size(); i++) {
                TubeEngine.Source sc = v.sources.get(i);
                String sRaw = PageRewriter.raw(sc.url, v.pageUrl);
                String sVr = "/tube/vr?site=" + enc(t.id) + "&url=" + enc(v.pageUrl) + "&s=" + i;
                b.append("<a class='chip").append(i == curIdx ? " on" : "").append(sc.hls ? " hls" : "").append("' href='/tube/v?site=").append(enc(t.id))
                 .append("&url=").append(enc(v.pageUrl)).append("&s=").append(i).append(vrOnly ? "&vr=1" : "")
                 .append("' data-src='").append(e(sRaw))
                 .append("' data-vr='").append(enc(sVr))
                 .append("' data-hls='").append(sc.hls ? "1" : "0")
                 .append("' onclick='return sw(this)'>").append(e(sc.label)).append("</a>");
            }
            b.append("<span class='sp'></span>").append(starBtn(v.pageUrl, v.title, v.poster == null ? "" : PageRewriter.raw(v.poster, v.pageUrl), "", curPath));
            b.append("</div>");

            if (!v.tags.isEmpty()) {
                b.append("<div class='tags'><span class='lbl'>").append(e(L("video.tags"))).append("</span>");
                for (String[] tg : v.tags) {
                    boolean isVrTag = TubeEngine.isVrText(tg[0].replace('-', ' ')) || TubeEngine.isVrText(tg[1]);
                    b.append("<a class='chip").append(isVrTag ? " vr" : "").append("' href='")
                     .append(listHref(t.id, null, -1, -1, null, tg[0], vrOnly || isVrTag && vrOnly)).append("'>#").append(e(tg[1])).append("</a>");
                }
                b.append("</div>");
            }

            b.append("<p class='hint'>").append(e(L("video.tip"))).append(" &nbsp; <a href='").append(e(src)).append("'>").append(e(L("video.direct")))
             .append("</a> · <a href='").append(e(PageRewriter.page(v.pageUrl))).append("'>").append(e(L("foot.orig"))).append("</a></p>");

            b.append("<script>function sw(a){var src=a.getAttribute('data-src');"
                    + "var pb=document.getElementById('pb');if(pb)pb.href=src;"
                    + "var vrb=document.getElementById('vrb');if(vrb)vrb.href='/tube/open-vr?path='+a.getAttribute('data-vr');"
                    + "var ex=document.getElementById('extb');if(ex)ex.href='/tube/ext?src='+encodeURIComponent(src)+'&hls='+a.getAttribute('data-hls');"
                    + "var qs=document.querySelectorAll('.qs .chip');for(var i=0;i<qs.length;i++)qs[i].className=qs[i].className.replace(' on','');"
                    + "a.className+=' on';"
                    + "if(a.getAttribute('data-hls')=='1'&&navigator.userAgent.indexOf('GoTubeApp')<0)return true;"
                    + "var v=document.getElementById('v');if(!v)return false;"
                    + "var t=v.currentTime||0;v.src=src;"
                    + "if(navigator.userAgent.indexOf('GoTubeApp')<0){"
                    + " v.addEventListener('loadedmetadata',function f(){v.removeEventListener('loadedmetadata',f);"
                    + " try{if(t>0)v.currentTime=t;}catch(x){}v.play();});v.load();}"
                    + "return false;}</script>");
        }
        if (!v.related.isEmpty()) {
            b.append("<h2>").append(e(L("video.related"))).append("</h2><div class='grid'>");
            for (TubeEngine.Item it : v.related) b.append(card(t, it, vrOnly));
            b.append("</div>");
        }
        return page(v.title.isEmpty() ? t.name : v.title, b.append("</div>").toString());
    }

    /** Index (in v.sources) der besten MP4-Quelle bis maxHeight; bevorzugt die gewaehlte, falls sie MP4 ist. -1 = keine MP4. */
    private static int pickMp4(List<TubeEngine.Source> sources, int sel, int maxHeight) {
        if (sel >= 0 && sel < sources.size() && !sources.get(sel).hls) return sel;
        List<TubeEngine.Source> mp4 = new ArrayList<TubeEngine.Source>();
        for (TubeEngine.Source s : sources) if (!s.hls) mp4.add(s);
        if (mp4.isEmpty()) return -1;
        TubeEngine.Source def = TubeEngine.pickDefault(mp4, maxHeight);
        return sources.indexOf(def);
    }

    /** Schlanke Kino-/VR-Seite fuer den Oculus Browser (<video> -> Vollbild = nativer Oculus-VR-Player). Nur MP4. */
    public static String vrWatch(SiteTemplate t, TubeEngine.VideoInfo v, int sel) {
        if (v.sources.isEmpty()) return video(t, v, sel, true);
        int curIdx = sel >= 0 && sel < v.sources.size() ? sel : v.sources.indexOf(TubeEngine.pickDefault(v.sources, 2160));
        String backV = "/tube/v?site=" + enc(t.id) + "&url=" + enc(v.pageUrl) + (v.vr ? "&vr=1" : "");
        StringBuilder b = new StringBuilder();
        b.append("<div class='wrap'><div class='bar-in' style='padding-left:0;padding-right:0'>")
         .append("<a class='brand' href='/tube").append(v.vr ? "?vr=1" : "").append("'>Go<b>Tube</b></a>")
         .append("<a class='btn' href='").append(backV).append("'>◀ ").append(e(L("vrw.videopage"))).append("</a>")
         .append("<a class='btn' href='/tube").append(v.vr ? "?vr=1" : "").append("'>").append(e(L("nav.home"))).append("</a>")
         .append("<a class='btn danger' href='/tube/quit'>").append(e(L("nav.quit"))).append("</a></div>");
        b.append("<h1 style='font-size:23px'>").append(e(v.title))
         .append(v.vr ? " <span class='bd vr' style='vertical-align:middle'>VR</span>" : "").append("</h1>");

        if (curIdx < 0) {
            b.append("<div class='note'>").append(e(L("hls.note"))).append("</div><p><a class='btn big pri' href='").append(backV).append("'>")
             .append(e(L("vrw.back"))).append("</a></p></div>");
            return page(v.title + " – VR", b.toString());
        }
        TubeEngine.Source cur = v.sources.get(curIdx);
        String src = PageRewriter.raw(cur.url, v.pageUrl);

        b.append("<div class='player'><video id='v' controls preload='auto' playsinline");
        if (v.poster != null) b.append(" poster='").append(e(PageRewriter.raw(v.poster, v.pageUrl))).append("'");
        b.append(" src='").append(e(src)).append("'></video>");
        b.append("<a id='vrfs' class='cta' href='#' onclick='return vrFs()'><span>").append(e(L("vrw.start"))).append("</span></a></div>");

        b.append("<div class='qs'><span class='lbl'>").append(e(L("video.quality"))).append("</span>");
        for (int i = 0; i < v.sources.size(); i++) {
            TubeEngine.Source s = v.sources.get(i);
            b.append("<a class='chip").append(i == curIdx ? " on" : "").append("' href='/tube/vr?site=").append(enc(t.id))
             .append("&url=").append(enc(v.pageUrl)).append("&s=").append(i).append("' data-src='")
             .append(e(PageRewriter.raw(s.url, v.pageUrl))).append("' onclick='return swVr(this)'>").append(e(s.label)).append("</a>");
        }
        b.append("</div><p class='hint'>").append(e(L("vrw.tip"))).append("</p>");
        b.append("<script>function swVr(a){var v=document.getElementById('v');var t=v.currentTime||0;"
               + "var qs=document.querySelectorAll('.qs .chip');for(var i=0;i<qs.length;i++)qs[i].className='chip';"
               + "a.className='chip on';v.src=a.getAttribute('data-src');"
               + "v.addEventListener('loadedmetadata',function f(){v.removeEventListener('loadedmetadata',f);"
               + "try{if(t>0)v.currentTime=t;}catch(x){}v.play();});v.load();return false;}</script></div>");
        return page((v.title.isEmpty() ? t.name : v.title) + " – VR", b.toString());
    }

    private static int pickIndex(List<TubeEngine.Source> sources, int sel, int maxHeight) {
        if (sources.isEmpty()) return -1;
        if (sel >= 0 && sel < sources.size()) return sel;
        TubeEngine.Source def = TubeEngine.pickDefault(sources, maxHeight);
        int idx = sources.indexOf(def);
        return idx >= 0 ? idx : 0;
    }

    public static String m3u(SiteTemplate t, List<TubeEngine.Item> items, String base) {
        StringBuilder b = new StringBuilder("#EXTM3U\n");
        for (TubeEngine.Item it : items) {
            b.append("#EXTINF:-1");
            if (it.thumb != null) b.append(" tvg-logo=\"").append(base).append(PageRewriter.raw(it.thumb, it.url)).append("\"");
            b.append(" group-title=\"").append(t.name).append("\",")
             .append(it.title.replace('\n', ' ').replace(',', ' ')).append(it.duration.isEmpty() ? "" : " (" + it.duration + ")")
             .append('\n').append(base).append("/tube/play?site=").append(enc(t.id)).append("&url=").append(enc(it.url)).append('\n');
        }
        return b.toString();
    }
}
