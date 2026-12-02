// Bake the neutral cloth relief in material coordinates. The Android mesh moves
// this continuous light field together with the page at runtime (including API 26).
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <vector>

namespace {
constexpr int width = 384, height = 248, texelsPerDp = 4;
constexpr int top = -36;
constexpr int w = width * texelsPerDp, h = height * texelsPerDp;
constexpr float pi = 3.14159265f;

float unit(float v) { return std::clamp(v, 0.f, 1.f); }
float smooth(float v) { v = unit(v); return v * v * (3 - 2 * v); }
float sq(float v) { return v * v; }

struct Pleat {
    float x0, y0, x1, y1, bend, endBend, breadth, elevation, lean;
};

// Sweep rolled crests out of two sides of a pinched hem, leaving a broad
// tensioned panel between them. The short return folds catch the side light.
constexpr Pleat pleats[] = {
    {-2, -4, -116, 157, -8,  5, 10, 12.7f, -1},
    {-3, 0, -148, 97,  -5, -5,  8, 10.5f, -1},
    {-28, 27, -134, 62, -8, -3, 6.5f, 8.3f, -1},
    {-6, 1, -56, -19,  5,  2,  5.8f, 2.3f, 1},
    {2, -3, 103, 175,    8, -3, 10.5f, 13.1f, 1},
    {3, -2, 153, 118,  10,  1,  8.6f, 10.8f, 1},
    {26, 26, 148, 49,   6,  6,  5.7f, 8.6f, 1},
    {8, -2, 64, -17,   -7, -2,  6.2f, 3.1f, -1}
};

float elevation(float x, float y) {
    float spread = 22 + .31f * std::max(0.f, y);
    float crown = std::exp(-.7f * sq(x / spread) - sq((y - 4) / 72));
    float z = 11 * crown * smooth((y + 30) / 30);
    for (const auto& p : pleats) {
        float dx = p.x1 - p.x0, dy = p.y1 - p.y0;
        float len = std::hypot(dx, dy);
        float t = ((x - p.x0) * dx + (y - p.y0) * dy) / sq(len);
        if (t <= 0 || t >= 1) continue;
        float arc = std::sin(pi * t);
        float bow = p.bend * arc + p.endBend * arc * (2 * t - 1);
        float distance = ((y - p.y0) * dx - (x - p.x0) * dy) / len - bow;
        float section = distance * p.lean / (p.breadth * (.21f + .93f * t + .28f * arc));
        float taper = smooth(t / .22f) * (1 - smooth((t - .39f) / .61f));
        // A steep rolled lip faces a long gently rounded flank.
        float ridge = std::exp(-sq(section * (section > 0 ? .69f : 1.83f)));
        float valley = std::exp(-sq((section + .80f) / .69f));
        z += p.elevation * taper * (ridge - .28f * valley);
    }
    return z;
}

uint8_t byte(float v) { return static_cast<uint8_t>(std::lround(255 * unit(v))); }
}

int main(int argc, char** argv) {
    if (argc != 3) return 1;
    std::vector<float> surface(w * h);
    for (int y = 0; y < h; ++y) {
        for (int x = 0; x < w; ++x) {
            surface[y*w + x] = elevation((x + .5f) / texelsPerDp - width * .5f,
                                         (y + .5f) / texelsPerDp + top);
        }
    }
    const auto at = [&](int x, int y) {
        return surface[std::clamp(y, 0, h - 1) * w + std::clamp(x, 0, w - 1)];
    };

    FILE* lighting = std::fopen(argv[1], "wb");
    FILE* relief = std::fopen(argv[2], "wb");
    if (!lighting || !relief) return 1;
    std::fprintf(lighting, "P7\nWIDTH %d\nHEIGHT %d\nDEPTH 4\nMAXVAL 255\nTUPLTYPE RGB_ALPHA\nENDHDR\n", w, h);
    std::fprintf(relief, "P5\n%d %d\n255\n", width, height);
    for (int y = 0; y < h; ++y) {
        for (int x = 0; x < w; ++x) {
            float dx = (at(x+1,y) - at(x-1,y)) * (.5f * texelsPerDp);
            float dy = (at(x,y+1) - at(x,y-1)) * (.5f * texelsPerDp);
            // The broad light is to the upper left of the paper. Trace the
            // height profile towards it for the shadow immediately under a lip.
            float light = (.52f * dx + .27f * dy + .81f) / std::sqrt(1 + dx*dx + dy*dy);
            float horizon = 0;
            for (int step : {3, 7, 13, 21, 33, 52, 82}) {
                float rise = at(x-step, y - (step+1)/2) - at(x,y);
                horizon = std::max(horizon, rise * texelsPerDp / (step * 1.118f));
            }
            float occlusion = smooth((horizon - .36f) / 1.8f);
            float gripContact = std::exp(-sq(((x + .5f) / texelsPerDp - width * .5f - 1) / 13)
                                         -sq(((y + .5f) / texelsPerDp + top - 1) / 7));
            float tone = (light - .81f) * .63f - .105f * occlusion - .22f * gripContact;
            bool lit = tone > 0;
            uint8_t rgba[] = {static_cast<uint8_t>(lit ? 255 : 39),
                              static_cast<uint8_t>(lit ? 251 : 30),
                              static_cast<uint8_t>(lit ? 246 : 37),
                              byte(lit ? 1.13f * tone : -.77f * tone)};
            std::fwrite(rgba, 1, 4, lighting);
            if (x % texelsPerDp == texelsPerDp/2 && y % texelsPerDp == texelsPerDp/2) {
                std::fputc(byte((at(x,y) + 8) / 40), relief);
            }
        }
    }
    std::fclose(lighting);
    std::fclose(relief);
}
