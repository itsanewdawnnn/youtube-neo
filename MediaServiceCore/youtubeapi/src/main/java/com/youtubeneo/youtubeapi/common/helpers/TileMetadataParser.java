package com.youtubeneo.youtubeapi.common.helpers;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Parses the two metadata lines of a TV tileRenderer (subscription feed, home rows, search V4).
 *
 * Line 0 normally holds the author / channel handle and line 1 holds stats, e.g.
 * "493K views • 10 days ago", "31 watching", "147K subscribers • 55 videos".
 * YouTube can return the stats line first and can swap the views/date order, so parts are
 * classified by content instead of fixed positions (same approach as NewPipeExtractor #1492).
 * When the text is localised and no hint matches, the parser falls back to the usual order:
 * first part = count, remaining parts = date.
 */
public final class TileMetadataParser {
    private static final String ITEMS_DIVIDER = " \u2022 ";
    private static final String PART_SEPARATOR_REGEX = "\\u2022|\\u00b7";

    // NOTE: use (?iu), not (?iU): Android's Pattern rejects the U (UNICODE_CHARACTER_CLASS)
    // flag with PatternSyntaxException, which fails the class initializer on ART.
    private static final Pattern DATE_HINT = Pattern.compile(
            "(?iu)(\\bago\\b|\\bstreamed\\b|\\bpremier(e|ed|es)\\b|\\bscheduled\\b|\\blive now\\b|"
                    + "\\btoday\\b|\\byesterday\\b|\\bjust now\\b|\\b(19|20)\\d{2}\\b|"
                    + "\\b(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\\b|"
                    // Indonesian / Malay
                    + "yang lalu|\\blalu\\b|baru saja|kemarin|hari ini|\\bmenit\\b|\\bjam\\b|\\bdetik\\b|"
                    + "\\bminggu\\b|\\bbulan\\b|\\btahun\\b|"
                    // Russian / Ukrainian
                    + "назад|сегодня|вчера|обновлено|премьер\\w*|стрим\\w*|эфир\\w*|"
                    + "\\bчас\\w*|\\bминут\\w*|\\bсекунд\\w*|\\bдн\\w*|\\bдень\\b|\\bдня\\b|\\bдней\\b|"
                    + "\\bнедел\\w*|\\bмесяц\\w*|\\bгод\\w*|\\bлет\\b|"
                    // Spanish / Portuguese / French / German
                    + "\\bhace\\b|\\bhoy\\b|\\bayer\\b|\\bhoras?\\b|\\bd[ií]as?\\b|\\bsemanas?\\b|"
                    + "\\bmeses\\b|\\baños?\\b|\\bh[aá]\\b|\\bhoje\\b|\\bontem\\b|\\batr[aá]s\\b|"
                    + "il y a|aujourd'hui|\\bhier\\b|\\bvor\\b|\\bheute\\b|\\bgestern\\b|"
                    // Japanese / Chinese / Korean
                    + "前|今天|昨天|어제|오늘)");
    private static final Pattern COUNT_HINT = Pattern.compile(
            "(?iu)(\\bview(s|ed)?\\b|\\bwatching\\b|\\bwaiting\\b|\\bsubscriber(s)?\\b|"
                    + "\\bvideos?\\b|\\bstream(s|ing)?\\b|"
                    // Indonesian / Malay
                    + "ditonton|penonton|menonton|tayangan|disukai|pelanggan|\\bsuka\\b|"
                    // Russian / Ukrainian
                    + "просмотр\\w*|зрител\\w*|смотрят|подписчик\\w*|видео|трансляц\\w*|"
                    // Spanish / Portuguese / French / German / Italian
                    + "\\bvistas?\\b|\\bviendo\\b|espectador\\w*|suscriptor\\w*|\\bv[ií]deos?\\b|"
                    + "visualiza\\w*|assistindo|inscritos|"
                    + "\\bvues\\b|spectateur\\w*|abonn[eé]\\w*|"
                    + "Aufrufe\\w*|Zuschauer\\w*|Abonnenten\\w*|visualizzazion\\w*|spettator\\w*|iscritt\\w*|"
                    // Japanese / Chinese / Korean
                    + "視聴|观看|觀看|正在观看|구독자|조회수|시청)");

    private TileMetadataParser() {
    }

    public static Result parse(List<String> line1Parts, List<String> line2Parts) {
        List<String> line1 = clean(line1Parts);
        List<String> line2 = clean(line2Parts);

        List<String> authorParts = null;
        List<String> statsParts = null;

        if (!line1.isEmpty() && !line2.isEmpty()) {
            if (looksLikeStats(line1) && !looksLikeStats(line2)) {
                statsParts = line1;
                authorParts = line2;
            } else {
                authorParts = line1;
                statsParts = line2;
            }
        } else if (!line1.isEmpty()) {
            if (looksLikeStats(line1)) {
                statsParts = line1;
            } else {
                authorParts = line1;
            }
        } else if (!line2.isEmpty()) {
            if (looksLikeStats(line2)) {
                statsParts = line2;
            } else {
                authorParts = line2;
            }
        }

        String author = authorParts != null ? joinNonSeparators(authorParts) : null;
        String[] stats = statsParts != null ? parseStats(statsParts) : new String[]{null, null};

        return new Result(author, stats[0], stats[1]);
    }

    private static List<String> clean(List<String> parts) {
        List<String> result = new ArrayList<>();
        if (parts != null) {
            for (String part : parts) {
                if (part == null) {
                    continue;
                }
                String trimmed = part.trim();
                if (!trimmed.isEmpty()) {
                    result.add(trimmed);
                }
            }
        }
        return result;
    }

    /**
     * @return {@code [viewCount, publishedTime]}
     */
    private static String[] parseStats(List<String> statsParts) {
        List<String> segments = new ArrayList<>();
        for (String part : statsParts) {
            for (String segment : part.split(PART_SEPARATOR_REGEX)) {
                String trimmed = segment.trim();
                if (!trimmed.isEmpty() && !isSeparator(trimmed)) {
                    segments.add(trimmed);
                }
            }
        }
        if (segments.isEmpty()) {
            return new String[]{null, null};
        }

        List<String> dates = new ArrayList<>();
        List<String> counts = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        int[] kinds = new int[segments.size()]; // 0 = unknown, 1 = count, 2 = date

        for (int i = 0; i < segments.size(); i++) {
            String segment = segments.get(i);
            // Check count first: a count can contain a 4-digit number (e.g. "2024 просмотров")
            // that would otherwise be mistaken for a year.
            if (COUNT_HINT.matcher(segment).find()) {
                counts.add(segment);
                kinds[i] = 1;
            } else if (DATE_HINT.matcher(segment).find()) {
                dates.add(segment);
                kinds[i] = 2;
            } else {
                unknown.add(segment);
            }
        }

        if (dates.isEmpty() && counts.isEmpty() && unknown.size() >= 2) {
            // Localised stats without a known keyword: first part = count, rest = date.
            boolean first = true;
            for (int i = 0; i < kinds.length; i++) {
                if (kinds[i] == 0) {
                    kinds[i] = first ? 1 : 2;
                    first = false;
                }
            }
        }

        // Rebuild in the original order so labels (e.g. "Композиция") keep their position.
        List<String> orderedCounts = new ArrayList<>();
        List<String> orderedDates = new ArrayList<>();
        for (int i = 0; i < segments.size(); i++) {
            if (kinds[i] == 2) {
                orderedDates.add(segments.get(i));
            } else {
                orderedCounts.add(segments.get(i));
            }
        }

        return new String[]{
                orderedCounts.isEmpty() ? null : join(orderedCounts, ITEMS_DIVIDER),
                orderedDates.isEmpty() ? null : join(orderedDates, ITEMS_DIVIDER)
        };
    }

    private static boolean looksLikeStats(List<String> parts) {
        int meaningful = 0;
        for (String part : parts) {
            for (String segment : part.split(PART_SEPARATOR_REGEX)) {
                String trimmed = segment.trim();
                if (trimmed.isEmpty() || isSeparator(trimmed)) {
                    continue;
                }
                meaningful++;
                if (DATE_HINT.matcher(trimmed).find() || COUNT_HINT.matcher(trimmed).find()) {
                    return true;
                }
            }
        }
        return meaningful > 1;
    }

    private static String joinNonSeparators(List<String> parts) {
        List<String> kept = new ArrayList<>();
        for (String part : parts) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty() && !isSeparator(trimmed)) {
                kept.add(trimmed);
            }
        }
        return kept.isEmpty() ? null : join(kept, " ");
    }

    private static String join(List<String> items, String divider) {
        StringBuilder builder = new StringBuilder();
        for (String item : items) {
            if (builder.length() > 0) {
                builder.append(divider);
            }
            builder.append(item);
        }
        return builder.length() > 0 ? builder.toString() : null;
    }

    private static boolean isSeparator(String text) {
        return text.equals("\u2022") || text.equals("\u00b7") || text.equals("-")
                || text.equals("|") || text.equals(":");
    }

    public static final class Result {
        private final String mAuthor;
        private final String mViewCount;
        private final String mPublishedTime;

        Result(String author, String viewCount, String publishedTime) {
            mAuthor = author;
            mViewCount = viewCount;
            mPublishedTime = publishedTime;
        }

        public String getAuthor() {
            return mAuthor;
        }

        public String getViewCountText() {
            return mViewCount;
        }

        public String getPublishedTime() {
            return mPublishedTime;
        }
    }
}
