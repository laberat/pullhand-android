package com.example.pullhand;

/** A searching gesture with holds and small fingertip adjustments between reaches. */
final class HandSearch {
    static final int DURATION = 3660;
    private static final int[] TIME = {0, 170, 405, 548, 885, 1030, 1350, 1480, 1880,
            2055, 2320, 2475, 2770, 2940, 3200, 3420, DURATION};
    private static final float[] REACH = {0, -.11f, -.72f, -.67f, .02f, .21f, .90f, .87f, .12f,
            .15f, -.44f, -.51f, -.20f, -.24f, .26f, .21f, 0};
    private static final float[] DIP = {0, 4, -1, 3, -5, -6, 4, 5, -1, 4, 0, 3, -5, 1, 2, 3, 0};
    private static final float[] FLEX = {0, 5, 15, 7, -5, -9, -14, -6, 8, -2, 14, 6, 3, 11, -8, -3, 0};
    private static final float[] CURL = {.08f, .18f, .04f, .22f, .07f, .13f, .05f, .25f, .11f,
            .22f, .12f, .19f, .33f, .15f, .06f, .21f, .08f};

    float sway;
    float elbow;
    float dip;
    float flex;
    float curl;

    void sample(float time) {
        sway = at(REACH, time);
        elbow = at(REACH, time - 105);
        dip = at(DIP, time - 24);
        flex = at(FLEX, time - 62);
        curl = at(CURL, time - 32);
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
        float motion = PullHandLayout.lerp(curve[segment], curve[segment + 1], 3 * square - 2 * cube);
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
