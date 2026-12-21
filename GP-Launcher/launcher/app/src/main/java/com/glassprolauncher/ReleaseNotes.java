package com.glassprolauncher;

import android.content.Context;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.LeadingMarginSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Release notes for the TV's glass panel: Glass Pro Launcher's own "What's new" (its CHANGELOG.md, packed into the
 * APK at build time) and a followed GitHub app's release notes. Markdown becomes plain lines: headings in bold,
 * list items with a bullet, links as their text; pictures, HTML, code fences and tables' rules are left out.
 */
final class ReleaseNotes {

    static final int HEADING = 0, BULLET = 1, TEXT = 2, BLANK = 3;

    /** One line as the TV shows it. text keeps ** around bold words (see render). */
    static final class Line {
        final int kind;
        final int level; // list depth, 0 = top
        String text;
        boolean row; // a table row: its own line, nothing joins onto it

        Line(int kind, int level, String text) {
            this.kind = kind;
            this.level = level;
            this.text = text;
        }
    }

    private static final Pattern IMAGE = Pattern.compile("!\\[[^\\]]*]\\([^)]*\\)");
    private static final Pattern LINK = Pattern.compile("\\[([^\\]]*)]\\([^)]*\\)");
    private static final Pattern AUTOLINK = Pattern.compile("<(https?://[^>\\s]+)>");
    private static final Pattern TAG = Pattern.compile("</?[a-zA-Z][^>]*>");
    private static final Pattern LIST = Pattern.compile("^(\\s*)([-*+]|\\d+[.)])\\s+(.*)$");
    private static final Pattern HEADING_LINE = Pattern.compile("^\\s{0,3}#{1,6}\\s+(.*?)\\s*#*\\s*$");
    private static final Pattern RULE = Pattern.compile("^\\s*([-*_]\\s*){3,}$");
    private static final Pattern TABLE_RULE = Pattern.compile("^\\s*\\|?\\s*:?-{2,}.*$");

    /** The section of CHANGELOG.md for this version ("4.2.0" → "## 4.2 · …"), without its heading; null if none. */
    static String section(String changelog, String version) {
        if (changelog == null || version == null) return null;
        String[] parts = version.split("\\.");
        // 4.2.0 is listed as 4.2; 4.0.1 as 4.0.1
        String want = parts.length >= 3 && parts[2].equals("0") ? parts[0] + "." + parts[1] : version;
        StringBuilder out = null;
        for (String line : changelog.split("\\r?\\n")) {
            if (line.startsWith("## ")) {
                if (out != null) break;
                String v = line.substring(3).trim().split("[\\s·]+")[0];
                if (v.equals(want) || v.equals(version)) out = new StringBuilder();
                continue;
            }
            if (out != null) out.append(line).append('\n');
        }
        if (out == null) return null;
        String s = out.toString().trim();
        return s.isEmpty() ? null : s;
    }

    /** Markdown into lines: wrapped lines joined, blank runs squeezed to one, nothing blank at either end. */
    static List<Line> parse(String md) {
        List<Line> lines = new ArrayList<>();
        if (md == null) return lines;
        boolean fence = false;
        for (String raw : md.replaceAll("(?s)<!--.*?-->", "").replace("\t", "    ").split("\\r?\\n")) {
            String t = raw.trim();
            if (t.startsWith("```") || t.startsWith("~~~")) {
                fence = !fence;
                continue;
            }
            if (fence) continue;
            if (t.isEmpty() || RULE.matcher(t).matches()) { // a blank line or a rule (---)
                blank(lines);
                continue;
            }
            if (t.startsWith("|") && TABLE_RULE.matcher(t).matches()) continue; // |---|---|
            Matcher h = HEADING_LINE.matcher(raw);
            if (h.matches()) {
                blank(lines);
                lines.add(new Line(HEADING, 0, inline(h.group(1))));
                continue;
            }
            Matcher m = LIST.matcher(raw);
            if (m.matches()) {
                String text = inline(m.group(3));
                if (!text.isEmpty()) lines.add(new Line(BULLET, Math.min(3, m.group(1).length() / 2), text));
                continue;
            }
            if (t.startsWith(">")) t = t.replaceFirst("^>+\\s*", "");
            boolean tableRow = t.startsWith("|");
            if (tableRow) t = t.replaceAll("^\\|\\s*|\\s*\\|$", "").replaceAll("\\s*\\|\\s*", " · ");
            String text = inline(t);
            if (text.isEmpty()) continue;
            if (tableRow) { // each row its own line; a cell left empty (a badge) leaves no extra dot
                Line row = new Line(TEXT, 0, text.replaceAll("\\s*·(\\s*·)+\\s*", " · ").replaceAll("^·\\s*|\\s*·$", ""));
                row.row = true;
                lines.add(row);
                continue;
            }
            Line last = lines.isEmpty() ? null : lines.get(lines.size() - 1);
            if (last != null && !last.row && (last.kind == TEXT || last.kind == BULLET)) last.text += " " + text; // a wrapped line
            else lines.add(new Line(TEXT, 0, text));
        }
        while (!lines.isEmpty() && lines.get(lines.size() - 1).kind == BLANK) lines.remove(lines.size() - 1);
        return lines;
    }

    private static void blank(List<Line> lines) {
        if (!lines.isEmpty() && lines.get(lines.size() - 1).kind != BLANK) lines.add(new Line(BLANK, 0, ""));
    }

    /** Links as their text, no pictures, HTML, code marks or escapes; ** stays for bold. */
    static String inline(String s) {
        s = IMAGE.matcher(s).replaceAll("");
        s = LINK.matcher(s).replaceAll("$1");
        s = AUTOLINK.matcher(s).replaceAll("$1");
        s = TAG.matcher(s).replaceAll("");
        // italics (*word*) show plain; bold-italic (***) stays bold
        s = s.replace("***", "**").replaceAll("(?<![*\\\\])\\*(?!\\*)", "");
        s = s.replace("`", "").replace("~~", "").replace("__", "")
                .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ")
                .replaceAll("\\\\([\\\\`*_{}\\[\\]()#+\\-.!|>])", "$1");
        return s.replaceAll("\\s+", " ").trim();
    }

    /** The lines as the panel draws them. */
    static CharSequence render(Context context, List<Line> lines) {
        float density = context.getResources().getDisplayMetrics().density;
        SpannableStringBuilder out = new SpannableStringBuilder();
        for (Line line : lines) {
            if (out.length() > 0) out.append('\n');
            int start = out.length();
            if (line.kind == BLANK) continue;
            if (line.kind == BULLET) {
                int indent = Math.round((4 + 18 * line.level) * density), hang = Math.round(16 * density);
                out.append(line.level == 0 ? "•  " : "◦  ");
                appendBold(out, line.text);
                out.setSpan(new LeadingMarginSpan.Standard(indent, indent + hang), start, out.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } else {
                appendBold(out, line.text);
                if (line.kind == HEADING) {
                    out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    out.setSpan(new RelativeSizeSpan(1.05f), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
        }
        return out;
    }

    private static void appendBold(SpannableStringBuilder out, String text) {
        String[] parts = text.split("\\*\\*", -1);
        for (int i = 0; i < parts.length; i++) {
            int start = out.length();
            out.append(parts[i]);
            // an odd part sits between two ** marks; an unmatched last ** is shown as plain text
            if (i % 2 == 1 && i < parts.length - 1) {
                out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
    }

    /** This version's section of the CHANGELOG.md packed into the APK, or null. */
    static String whatsNew(Context context, String version) {
        try (InputStream in = context.getAssets().open("CHANGELOG.md")) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) bytes.write(buf, 0, n);
            return section(bytes.toString("UTF-8"), version);
        } catch (Exception e) {
            return null;
        }
    }

    /** Whether the What's new panel shows once after Glass Pro Launcher updates (Settings › Updates). */
    static boolean showAfterUpdate(Context context) {
        return context.getSharedPreferences("home", Context.MODE_PRIVATE).getBoolean("whatsNew", true);
    }

    static void setShowAfterUpdate(Context context, boolean on) {
        context.getSharedPreferences("home", Context.MODE_PRIVATE).edit().putBoolean("whatsNew", on).apply();
        SharedState.sync(context);
    }

    private ReleaseNotes() {}
}
