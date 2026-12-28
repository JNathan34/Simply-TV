package uk.plexpoint.tvhome;

/** One short Plex PIN for the QR code and the manual plex.tv/link route. */
final class PlexLink {
    private PlexLink(){}
    static String auth(String code){
        if(code==null||!code.matches("[a-zA-Z0-9]{4}"))
            throw new IllegalArgumentException("Invalid Plex TV code");
        // For strong=false, Plex requires its TV link page. Its separate
        // Auth App accepts long PINs and cannot redeem a short TV code.
        return "https://plex.tv/link/?pin="+code;
    }
}
