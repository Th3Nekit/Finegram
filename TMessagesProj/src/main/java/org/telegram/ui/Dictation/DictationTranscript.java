

package org.telegram.ui.Dictation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

public class DictationTranscript {

    public interface Log {
        void d(String msg);
    }

    private final StringBuilder committed = new StringBuilder();
    private String sessionDone = "";
    private String partial = "";
    private boolean partialLead;
    private int session = -1;
    private boolean sessionOpen;
    private Log log;

    public void setLog(Log log) {
        this.log = log;
    }

    private void log(String s) {
        if (log != null) log.d(s);
    }


    public void beginSession(int id) {
        if (sessionOpen) closeSession("superseded");
        session = id;
        sessionOpen = true;
        sessionDone = "";
        partial = "";
        partialLead = false;
        log("session " + id + " begin");
    }

    public int currentSession() {
        return session;
    }

    public boolean isOpen(int id) {
        return sessionOpen && id == session;
    }


    public boolean onPartial(int id, String text) {
        if (!isOpen(id)) {
            log("session " + id + " STALE partial ignored (current " + session + ", open " + sessionOpen + "): " + clip(text));
            return false;
        }
        if (text == null) return false;
        final String before = text();
        applyPartial(text.trim(), !text.isEmpty() && Character.isWhitespace(text.charAt(0)));
        return !before.equals(text());
    }


    public boolean onFinal(int id, String text) {
        if (!isOpen(id)) {
            log("session " + id + " STALE final ignored (current " + session + ", open " + sessionOpen + "): " + clip(text));
            return false;
        }
        final String before = text();
        final String t = text == null ? "" : text.trim();
        if (!t.isEmpty()) {
            final List<String> fw = words(t);
            final List<String> dw = words(sessionDone);
            if (!dw.isEmpty() && startsWithWords(fw, dw, Math.min(3, dw.size()))) {

                sessionDone = "";
                partial = t;
            } else {
                applyPartial(t);
            }
        }
        closeSession("final");
        return !before.equals(text());
    }


    public boolean onSegment(int id, String text) {
        if (!isOpen(id)) {
            log("session " + id + " STALE segment ignored: " + clip(text));
            return false;
        }
        final String before = text();
        if (text != null && !text.trim().isEmpty()) applyPartial(text.trim());
        sessionDone = join(sessionDone, partial);
        partial = "";
        partialLead = false;
        return !before.equals(text());
    }


    public void endSession(int id, String why) {
        if (!isOpen(id)) {
            log("session " + id + " end(" + why + ") for a closed session ignored");
            return;
        }
        closeSession(why);
    }


    public void restartSession(int id) {
        if (!isOpen(id)) return;
        log("session " + id + " restarted (language switch): dropped " + clip(join(sessionDone, partial)));
        sessionDone = "";
        partial = "";
        partialLead = false;
    }


    public void discardSession(int id) {
        if (!isOpen(id)) return;
        log("session " + id + " discarded: " + clip(join(sessionDone, partial)));
        sessionDone = "";
        partial = "";
        partialLead = false;
        sessionOpen = false;
    }

    private void closeSession(String why) {
        final String s = join(sessionDone, partial);
        sessionDone = "";
        partial = "";
        partialLead = false;
        sessionOpen = false;
        if (!s.isEmpty()) {
            final String add = dedupAgainst(committed.toString(), s);
            if (!add.isEmpty()) {
                final String merged = join(committed.toString(), add);
                committed.setLength(0);
                committed.append(merged);
            }
            log("session " + session + " close(" + why + ") +\"" + clip(add) + "\" → " + committed.length() + " chars");
        } else {
            log("session " + session + " close(" + why + ") empty");
        }
    }

    private void applyPartial(String t) {
        applyPartial(t, partialLead);
    }


    private void applyPartial(String t, boolean lead) {

        t = dedupAgainst(committed.toString(), t);
        if (t.isEmpty()) return;

        if (!sessionDone.isEmpty()) {
            final List<String> tw = words(t), dw = words(sessionDone);
            if (startsWithWords(tw, dw, dw.size())) {
                t = dropWords(t, dw.size());
                if (t.isEmpty()) {
                    partial = "";
                    return;
                }
            } else {
                t = dedupAgainst(sessionDone, t);
                if (t.isEmpty()) return;
            }
        }
        if (!partial.isEmpty() && (lead && !partialLead || isNewPhrase(partial, t))) {
            log("session " + session + " phrase reset: kept \"" + clip(partial) + "\", new \"" + clip(t) + "\"");
            sessionDone = join(sessionDone, partial);
            t = dedupAgainst(sessionDone, t);
        }
        partial = t;
        partialLead = lead;
    }


    static boolean isNewPhrase(String prev, String next) {
        final List<String> p = words(prev), n = words(next);
        if (p.isEmpty() || n.isEmpty()) return false;
        if (p.size() == 1) {

            final String w = p.get(0);
            return n.size() >= 3 && !n.contains(w) && !similar(w, n.get(0)) && w.charAt(0) != n.get(0).charAt(0);
        }

        final int k = Math.min(4, Math.min(p.size(), n.size()));
        int same = 0;
        for (int i = 0; i < k; i++) {
            final String w = p.get(i);
            for (int j = Math.max(0, i - 1); j <= Math.min(n.size() - 1, i + 1); j++) {
                if (w.equals(n.get(j)) || similar(w, n.get(j))) {
                    same++;
                    break;
                }
            }
        }
        if (same >= Math.max(1, (k + 1) / 2)) return false;

        if (n.size() < p.size() && startsWithWords(p, n, n.size())) return false;
        return true;
    }

    private static boolean similar(String a, String b) {
        if (a.length() < 3 || b.length() < 3) return false;

        final int k = Math.min(3, Math.min(a.length(), b.length()));
        return a.regionMatches(0, b, 0, k) && Math.abs(a.length() - b.length()) <= 4;
    }


    static String dedupAgainst(String base, String add) {
        if (base.isEmpty() || add.isEmpty()) return add;
        final List<String> b = words(base), a = words(add);
        if (a.isEmpty()) return add;

        if (b.size() >= 2 && startsWithWords(a, b, b.size())) {
            return dropWords(add, b.size());
        }

        if (a.size() >= 3 && a.size() <= b.size() && endsWithWords(b, a)) {
            return "";
        }
        final int max = Math.min(16, Math.min(a.size(), b.size()));
        for (int k = max; k >= 3; k--) {
            boolean ok = true;
            for (int i = 0; i < k; i++) {
                if (!b.get(b.size() - k + i).equals(a.get(i))) {
                    ok = false;
                    break;
                }
            }
            if (ok) return dropWords(add, k);
        }
        return add;
    }

    public String text() {
        return join(join(committed.toString(), sessionDone), partial);
    }


    public int stableLength() {
        final String s = join(committed.toString(), sessionDone);
        return partial.isEmpty() ? s.length() : Math.min(s.length() + 1, text().length());
    }


    public boolean sessionEmpty() {
        return sessionDone.isEmpty() && partial.isEmpty();
    }

    public String committedText() {
        return committed.toString();
    }


    private static final HashSet<String> FUNCTION_WORDS = new HashSet<>(Arrays.asList(
        "a", "an", "and", "the", "but", "so", "or", "to", "of", "in", "on", "at", "for", "with", "it", "it's", "that", "this",
        "these", "those", "then", "than", "also", "because", "which", "who", "if", "when", "while", "just", "like", "is", "are",
        "was", "were", "be", "been", "we", "you", "they", "he", "she", "my", "our", "your", "their", "his", "her", "not", "as",
        "what", "how", "why", "where", "there", "here", "now", "do", "does", "did", "have", "has", "had", "will", "would", "can", "could", "should", "maybe", "really", "very", "too",
        "и", "а", "но", "что", "как", "это", "в", "во", "на", "с", "со", "к", "по", "за", "из", "у", "о", "об", "от", "до",
        "для", "что-то", "где", "почему", "зачем", "сейчас", "не", "ни", "же", "ли", "бы", "то", "так", "там", "тут", "вот", "ну", "или", "если", "когда", "потому",
        "чтобы", "мы", "вы", "он", "она", "они", "оно", "ты", "я", "мой", "моя", "мне", "меня", "его", "её", "их", "был",
        "была", "было", "были", "будет", "уже", "ещё", "еще", "тоже", "очень", "просто", "наверное", "может"));

    static String join(String a, String b) {
        a = a == null ? "" : a.trim();
        b = b == null ? "" : b.trim();
        if (a.isEmpty()) return b;
        if (b.isEmpty()) return a;
        final char last = a.charAt(a.length() - 1);
        final boolean sentenceEnd = last == '.' || last == '?' || last == '!' || last == '…';
        final int cp = b.codePointAt(0);
        if (sentenceEnd) {
            if (Character.isLowerCase(cp)) {
                b = new String(Character.toChars(Character.toUpperCase(cp))) + b.substring(Character.charCount(cp));
            }
        } else if (Character.isUpperCase(cp)) {
            int e = 0;
            while (e < b.length() && Character.isLetter(b.charAt(e)) || e < b.length() && b.charAt(e) == '\'') e++;
            final String w = b.substring(0, e).toLowerCase(Locale.ROOT);
            final boolean restLower = b.substring(Character.charCount(cp), e).equals(b.substring(Character.charCount(cp), e).toLowerCase(Locale.ROOT));
            if (restLower && FUNCTION_WORDS.contains(w)) {
                b = new String(Character.toChars(Character.toLowerCase(cp))) + b.substring(Character.charCount(cp));
            }
        }
        return a + " " + b;
    }


    static List<String> words(String s) {
        final ArrayList<String> out = new ArrayList<>();
        if (s == null) return out;
        for (String w : s.trim().split("\\s+")) {
            final String n = norm(w);
            if (!n.isEmpty()) out.add(n);
        }
        return out;
    }

    private static String norm(String w) {
        final StringBuilder sb = new StringBuilder();
        for (int i = 0; i < w.length(); i++) {
            final char c = w.charAt(i);
            if (Character.isLetterOrDigit(c) || c == '\'') sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }

    private static boolean startsWithWords(List<String> s, List<String> prefix, int n) {
        if (n <= 0 || s.size() < n || prefix.size() < n) return false;
        for (int i = 0; i < n; i++) if (!s.get(i).equals(prefix.get(i))) return false;
        return true;
    }

    private static boolean endsWithWords(List<String> s, List<String> suffix) {
        if (suffix.size() > s.size()) return false;
        final int off = s.size() - suffix.size();
        for (int i = 0; i < suffix.size(); i++) if (!s.get(off + i).equals(suffix.get(i))) return false;
        return true;
    }


    private static String dropWords(String s, int n) {
        final String[] parts = s.trim().split("\\s+");
        int seen = 0, i = 0;
        while (i < parts.length && seen < n) {
            if (!norm(parts[i]).isEmpty()) seen++;
            i++;
        }
        final StringBuilder sb = new StringBuilder();
        for (; i < parts.length; i++) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(parts[i]);
        }
        return sb.toString();
    }


    static String clip(String s) {
        if (s == null) return "null";
        return "<" + s.length() + " chars>";
    }
}
