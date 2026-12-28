package uk.plexpoint.tvhome;

public final class SearchTextCheck {
    private static int checked;
    private static void expect(String value,String expected){
        if(!expected.equals(value))throw new AssertionError("Expected "+expected+" but got "+value);
        checked++;
    }
    public static void main(String[] args){
        expect(SearchText.alternative("moon landings"),"moon landing");
        expect(SearchText.alternative("What is Apollo 11?"),"Apollo 11");
        expect(SearchText.alternative("Who’s Alan Turing?"),"Alan Turing");
        expect(SearchText.alternative("show   me  space documentaries"),"space documentary");
        expect(SearchText.alternative("Toy Story"),"");
        expect(SearchText.alternative("Venus"),"");
        expect(SearchText.alternative("Mars"),"");
        expect(SearchText.alternative("who is @example"),"");
        expect(SearchText.alternative("\"animated movies\""),"");
        expect(SearchText.alternative("https://example.com/films"),"");
        expect(SearchText.videoOverview("Explore the Moon.\nhttps://example.com"),"Explore the Moon.");
        expect(SearchText.videoOverview("Use code MOON for 10% off."),"");
        expect(SearchText.videoOverview("Check https://example.com"),"");
        expect(SearchText.videoOverview("How did the BBC film this?"),"How did the BBC film this?");
        System.out.println(checked+" search and description checks passed.");
    }
}
