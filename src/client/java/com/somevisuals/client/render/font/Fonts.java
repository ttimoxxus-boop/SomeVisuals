package com.somevisuals.client.render.font;

public final class Fonts {

    private static final String DIR = "/assets/somevisuals/fonts/";

    public static final FontRenderer REGULAR = new FontRenderer("somevisuals_inter_regular",
            DIR + "inter-latin-400.ttf", DIR + "inter-cyrillic-400.ttf");

    public static final FontRenderer SEMIBOLD = new FontRenderer("somevisuals_inter_semibold",
            DIR + "inter-latin-600.ttf", DIR + "inter-cyrillic-600.ttf");

    private Fonts() {
    }
}
