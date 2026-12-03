package com.example.pullhand;

/** The hand lifts to travel and lowers only after it reaches a new spot. */
final class HandSearch {
    static final int DURATION = 2770;
    // Left touch, right touch, then a shallower touch on the way back.
    private static final int[] TIME = {
            0, 150, 335, 435, 510, 610, 760, 970, 1082, 1186, 1252, 1370,
            1510, 1705, 1875, 1985, 2050, 2168, 2320, 2580, DURATION
    };
    private static final float[] REACH = {
            0, -.14f, -.73f, -.75f, -.74f, -.73f, -.39f, .62f, .83f, .85f, .82f, .81f,
            .47f, -.23f, -.55f, -.57f, -.54f, -.54f, -.24f, 0, 0
    };
    private static final float[] DIP = {
            0, -11, -12, 9, 8, -10, -15, -14, -11, 9, 8, -12, -15, -14, -10, 6, 7, -9, -13, -2, 0
    };
    private static final float[] FLEX = {
            0, 6, 11, 1, -4, 10, 8, -10, -11, -1, 4, -12, -9, 7, 11, 1, -3, 8, 5, -2, 0
    };
    private static final float[] CURL = {
            .08f, .06f, .03f, .14f, .41f, .07f, .04f, .05f, .03f, .16f, .43f, .08f,
            .04f, .06f, .03f, .13f, .36f, .08f, .05f, .09f, .08f
    };
    private static final float[] THUMB = {
            .13f, .29f, .36f, .36f, .46f, .23f, .30f, .30f, .36f, .36f, .48f, .24f,
            .30f, .29f, .36f, .35f, .45f, .21f, .30f, .18f, .13f
    };

    float sway;
    float elbow;
    float dip;
    float flex;
    float curl;
    float thumb;

    void sample(float time) {
        sway = at(REACH, time);
        elbow = at(REACH, time - 105);
        dip = at(DIP, time);
        flex = at(FLEX, time - 24);
        curl = at(CURL, time - 23);
        thumb = at(THUMB, time - 35);
    }

    private static float at(float[] curve, float time) {
        time = (time % DURATION + DURATION) % DURATION;
        int segment = 0;
        while (time >= TIME[segment + 1]) {
            segment++;
        }
        float duration = TIME[segment + 1] - TIME[segment];
        float phase = (time - TIME[segment]) / duration;
        float square = phase * phase;
        float cube = square * phase;
        float motion = PullHandScene.lerp(curve[segment], curve[segment + 1], 3 * square - 2 * cube);
        return motion + duration * ((cube - 2 * square + phase) * velocity(curve, segment)
                + (cube - square) * velocity(curve, segment + 1));
    }

    private static float velocity(float[] curve, int key) {
        int last = TIME.length - 1;
        if (key == last) {
            key = 0;
        }
        int previous = key == 0 ? last - 1 : key - 1;
        int previousTime = key == 0 ? TIME[previous] - DURATION : TIME[previous];
        float first = (curve[key] - curve[previous]) / (TIME[key] - previousTime);
        float second = (curve[key + 1] - curve[key]) / (TIME[key + 1] - TIME[key]);
        return first * second <= 0 ? 0 : 2 * first * second / (first + second);
    }
}
