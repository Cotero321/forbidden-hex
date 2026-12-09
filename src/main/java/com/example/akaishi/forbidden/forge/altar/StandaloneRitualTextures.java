package com.example.akaishi.forbidden.forge.altar;

import java.awt.image.BufferedImage;

final class StandaloneRitualTextures {
    private StandaloneRitualTextures() {}

    static BufferedImage create(String name) {
        return switch (name) {
            case "candelabrum" -> draw("12345abcdpqrstw", new int[]{0x332e3a, 0x413846, 0x574651, 0x72513f, 0xa2733d, 0xaa8864, 0xd1ad7b, 0xe4c494, 0xf5dda9, 0xbd643b, 0xe18c42, 0xf5b956, 0xffdf8b, 0xfff1ba, 0x514239}, """
                    bwcaqrst32322232
                    ddcbrstt34323323
                    dcbbsrqp23322233
                    cbbarqqp22232322
                    1233433334333342
                    2345444454444453
                    3234433334333342
                    2213222232222321
                    2334332344332343
                    3435443454443454
                    2324332344332342
                    1213221233221231
                    1223222232222321
                    2334333343333432
                    3445444454444543
                    1222322223222321
                    """);
            case "large_candelabrum" -> draw("123456abcdpqrstw", new int[]{0x282330, 0x38303f, 0x4d3d50, 0x76513c, 0xb9883d, 0xdfb753, 0xa0805e, 0xb8986d, 0xd4b488, 0xecd3a1, 0xad4d2e, 0xd87032, 0xf39b44, 0xfbd47a, 0xffeaa6, 0x514239}, """
                    dwcbqrsr11121211
                    dccbrstt22223212
                    dcbarrsq22121221
                    ccbaqpqp11221221
                    1233223454322332
                    2344334565433443
                    2223223454322322
                    1212222343222212
                    2343322332233432
                    3454433443344543
                    2223322332233222
                    1322223232232223
                    2433234343342334
                    3544345454453445
                    2433234343342334
                    1222122322231222
                    """);
            case "sacred_candelabrum" -> draw("12345abcdpqrstw", new int[]{0x2b2636, 0x3d3449, 0x514460, 0x6e5279, 0xac8554, 0x748979, 0xa4ad8e, 0xc6c89b, 0xe5dbaf, 0x32796c, 0x55a58a, 0x80d7b1, 0xbcf3cc, 0xedffde, 0x514239}, """
                    dwcbprsr23222332
                    dcbaqrst23323332
                    dcbbrsrq22222322
                    cbbaqqrp23223222
                    1234344444434321
                    2345455555545432
                    1233433333343321
                    1223322222233221
                    2334322343223432
                    2323223454322322
                    3434322343223433
                    2323222232222322
                    1233322332233321
                    2344433443344432
                    3455544554455543
                    1222322232223221
                    """);
            case "offering_pedestal" -> draw("23456b17", new int[]{0x322b3a, 0x3c3546, 0x494154, 0x5d5169, 0xc29a50, 0x624575, 0x27232d, 0xdfb64f}, """
                    5665555665313434
                    6544444456323434
                    6433333346323434
                    5434334345323444
                    5433bb3345323544
                    5433bb3345323544
                    5434334345323444
                    6433333346323434
                    6544444456323434
                    5665555665313434
                    5655555565433334
                    6766666676434434
                    3434444343434434
                    4544444454434434
                    5655555565433334
                    2312222132312223
                    """);
            default -> throw new IllegalArgumentException("Unknown ritual texture: " + name);
        };
    }

    private static BufferedImage draw(String keys, int[] colors, String pixels) {
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        String[] rows = pixels.split("\n");
        for (int row = 0; row < 16; row++) {
            for (int column = 0; column < 16; column++) {
                image.setRGB(column, row, 0xff000000 | colors[keys.indexOf(rows[row].charAt(column))]);
            }
        }
        return image;
    }
}
