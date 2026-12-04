package de.gobrowser.lite;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Iterator;
import java.util.Locale;

/** Kleiner Ringpuffer-Log. Auf der Brille unter http://127.0.0.1:8080/log ansehbar. */
public final class ProxyLog {
    private static final int MAX = 300;
    private static final ArrayDeque<String> LINES = new ArrayDeque<>();
    private static final SimpleDateFormat FMT = new SimpleDateFormat("HH:mm:ss", Locale.GERMANY);

    private ProxyLog() {}

    public static synchronized void i(String msg) {
        String line = FMT.format(new Date()) + "  " + msg;
        System.out.println("GoProxy: " + line);
        LINES.addLast(line);
        while (LINES.size() > MAX) LINES.removeFirst();
    }

    public static void e(String msg, Throwable t) {
        i("FEHLER " + msg + ": " + t.getClass().getSimpleName() + " - " + t.getMessage());
    }

    public static synchronized String dump() {
        StringBuilder sb = new StringBuilder();
        Iterator<String> it = LINES.descendingIterator();
        while (it.hasNext()) sb.append(it.next()).append('\n');
        return sb.toString();
    }
}
