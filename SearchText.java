package uk.plexpoint.tvhome;

import java.util.Locale;
import java.util.regex.Pattern;

final class SearchText {
    private static final Pattern INTRO=Pattern.compile(
        "^(?:(?:who|what) (?:is|was|are|were)|(?:who|what)['’]s|tell me about|show me|look up)\\s+",Pattern.CASE_INSENSITIVE);
    private static final Pattern PLURAL=Pattern.compile(
        ".*(?:ings|tions|ments|ships|films|movies|shows|seasons|episodes|trailers|documentaries|videos|songs|albums|games)$");
    private static final Pattern PROMO=Pattern.compile(
        "https?://|www\\.|\\b(?:sponsored|sponsor|discount|coupon|affiliate|giveaway|promo code|use code|use my code|free trial)\\b|\\d+% off",
        Pattern.CASE_INSENSITIVE);

    // Only after an empty Google result. Never broaden a quoted query, URL or address.
    static String alternative(String query){
        String clean=query.trim().replaceAll("\\s+"," ");
        if(clean.contains("\"")||clean.contains("@")||clean.contains("://")||clean.contains("/"))return "";
        String term=INTRO.matcher(clean).replaceFirst("").replaceFirst("[?!.]+$","").trim();
        String lower=term.toLowerCase(Locale.ROOT);
        if(PLURAL.matcher(lower).matches()){
            term=lower.endsWith("documentaries")?term.substring(0,term.length()-3)+"y":term.substring(0,term.length()-1);
        }
        return term.length()<3||term.equalsIgnoreCase(clean)?"":term;
    }

    // The first line is optional. Keep promotional copy and raw links out of the TV summary.
    static String videoOverview(String raw){
        String line=raw.trim().split("[\\r\\n]",2)[0].trim();
        if(line.isEmpty()||PROMO.matcher(line).find())return "";
        return line.substring(0,Math.min(420,line.length()));
    }
    private SearchText(){}
}
