#pragma once

#include "scene.h"

#include "include/core/SkM44.h"
#include <algorithm>
#include <array>
#include <cmath>
#include <string>
#include <vector>

namespace am::deform {

constexpr int kCage = 27;

inline bool Is(const std::string& name) { return name.compare(0, 5, "mesh.") == 0 || name.compare(0, 5, "cage.") == 0; }

inline float Hash(int x, int y, int z) {
    uint32_t h = (uint32_t)x * 374761393u + (uint32_t)y * 668265263u + (uint32_t)z * 2147483647u;
    h = (h ^ (h >> 13)) * 1274126177u;
    return (float)((h ^ (h >> 16)) & 0xffffff) / 0xffffff;
}

inline float Noise(SkV3 p) {
    const float fx = std::floor(p.x), fy = std::floor(p.y), fz = std::floor(p.z);
    const int x = (int)fx, y = (int)fy, z = (int)fz;
    const auto ease = [](float v) { return v * v * v * (v * (v * 6 - 15) + 10); };
    const float u = ease(p.x - fx), v = ease(p.y - fy), w = ease(p.z - fz);
    const auto row = [&](int dy, int dz) { return std::lerp(Hash(x, y + dy, z + dz), Hash(x + 1, y + dy, z + dz), u); };
    return std::lerp(std::lerp(row(0, 0), row(1, 0), v), std::lerp(row(0, 1), row(1, 1), v), w) * 2 - 1;
}

struct Box {
    SkV3 low{0, 0, 0}, high{0, 0, 0};
};

inline Box BoxOf(const std::vector<float>& at) {
    Box b;
    if (at.size() < 3) return b;
    b.low = b.high = {at[0], at[1], at[2]};
    for (size_t i = 3; i + 2 < at.size(); i += 3) {
        b.low = {std::min(b.low.x, at[i]), std::min(b.low.y, at[i + 1]), std::min(b.low.z, at[i + 2])};
        b.high = {std::max(b.high.x, at[i]), std::max(b.high.y, at[i + 1]), std::max(b.high.z, at[i + 2])};
    }
    return b;
}

inline SkV3 CageRest(const Box& box, int i) {
    return {std::lerp(box.low.x, box.high.x, (i % 3) * 0.5f), std::lerp(box.low.y, box.high.y, (i / 3 % 3) * 0.5f), std::lerp(box.low.z, box.high.z, (i / 9) * 0.5f)};
}

inline std::array<SkV3, kCage> CageMoves(const Layer& l, float t, bool* any) {
    std::array<SkV3, kCage> moves{};
    for (const Property& p : l.props) {
        if (p.name.compare(0, 5, "cage.") != 0 || p.name.size() < 8 || p.name[p.name.size() - 2] != '.') continue;
        const int i = atoi(p.name.c_str() + 5);
        const char axis = p.name.back();
        const float v = p.anim.get(0, t, 0);
        if (i < 0 || i >= kCage || axis < 'x' || axis > 'z' || !std::isfinite(v) || v == 0) continue;
        (axis == 'x' ? moves[(size_t)i].x : axis == 'y' ? moves[(size_t)i].y : moves[(size_t)i].z) = std::clamp(v, -20.0f, 20.0f);
        if (any) *any = true;
    }
    return moves;
}

struct Warp {
    int axis = 1;
    float twist = 0, bend = 0, turn = 0, taper = 0, stretch = 1, bulge = 0, round = 0, inflate = 0, skew = 0;
    float wave = 0, count = 2, phase = 0, noise = 0, size = 3, drift = 0, explode = 0, tumble = 0;
    Box box;
    bool caged = false, bends = false;
    std::array<SkV3, kCage> cage{};

    Warp(const Layer& l, const Model& m, float t, double timeMs) {
        if (std::none_of(l.props.begin(), l.props.end(), [](const Property& p) { return Is(p.name); })) return;
        const auto read = [&](const char* name, float own, float low, float high) { const float v = l.value(name, 0, t, own); return std::isfinite(v) ? std::clamp(v, low, high) : own; };
        axis = (int)std::lround(read("mesh.axis", 1, 0, 2));
        twist = read("mesh.twist", 0, -36000, 36000) * 0.01745329252f;
        bend = read("mesh.bend", 0, -720, 720) * 0.01745329252f;
        turn = read("mesh.bendTurn", 0, -36000, 36000) * 0.01745329252f;
        taper = read("mesh.taper", 0, -3, 3);
        stretch = read("mesh.stretch", 1, 0.05f, 10);
        bulge = read("mesh.bulge", 0, -1, 4);
        round = read("mesh.round", 0, -1, 1);
        skew = read("mesh.skew", 0, -5, 5);
        inflate = read("mesh.inflate", 0, -1, 2);
        const double seconds = (l.steppedMs(timeMs) - l.startTime) / 1000;
        wave = read("mesh.wave", 0, -2, 2);
        count = read("mesh.waveCount", 2, 0, 30);
        phase = (float)std::fmod(seconds * read("mesh.waveSpeed", 0, -20, 20), 1.0) * 6.2831853f;
        noise = read("mesh.noise", 0, -2, 2);
        size = read("mesh.noiseSize", 3, 0.1f, 40);
        drift = (float)std::fmod(seconds * read("mesh.noiseSpeed", 0, -20, 20), 4096.0);
        explode = read("mesh.explode", 0, 0, 20);
        tumble = read("mesh.tumble", 0, -3600, 3600) * 0.01745329252f;
        cage = CageMoves(l, t, &caged);
        bends = caged || twist != 0 || bend != 0 || taper != 0 || stretch != 1 || bulge != 0 || round != 0 || skew != 0 || inflate != 0 || wave != 0 || noise != 0;
        if (bends || explode != 0) box = BoxOf(m.positions);
    }

    bool active() const { return bends || explode != 0; }

    SkV3 at(SkV3 p, SkV3 n) const {
        if (caged) {
            const SkV3 span = box.high - box.low;
            const auto weights = [](float u) { return std::array<float, 3>{(1 - u) * (1 - u), 2 * u * (1 - u), u * u}; };
            const auto a = weights(span.x > 1e-5f ? (p.x - box.low.x) / span.x : 0.5f), b = weights(span.y > 1e-5f ? (p.y - box.low.y) / span.y : 0.5f),
                       c = weights(span.z > 1e-5f ? (p.z - box.low.z) / span.z : 0.5f);
            SkV3 sum{0, 0, 0};
            for (int i = 0; i < kCage; i++) sum = sum + cage[(size_t)i] * (a[(size_t)(i % 3)] * b[(size_t)(i / 3 % 3)] * c[(size_t)(i / 9)]);
            p = p + sum;
        }
        const SkV3 mid = (box.low + box.high) * 0.5f;
        const int i = axis, j = (axis + 1) % 3, k = (axis + 2) % 3;
        const auto get = [](const SkV3& v, int c) { return c == 0 ? v.x : c == 1 ? v.y : v.z; };
        const float half = std::max((get(box.high, i) - get(box.low, i)) / 2, 1e-4f);
        float along = get(p, i) - get(mid, i), u = get(p, j) - get(mid, j), v = get(p, k) - get(mid, k);
        const float h = along / half;
        if (round != 0) {
            const float length = std::sqrt(along * along + u * u + v * v);
            if (length > 1e-5f) { const float s = std::lerp(1.0f, 0.8f / length, round); along *= s; u *= s; v *= s; }
        }
        const float wide = std::max(1 + taper * h * 0.5f, 0.0f) * std::max(1 + bulge * (1 - std::min(h * h, 1.0f)), 0.0f) / std::sqrt(stretch);
        along *= stretch;
        u *= wide;
        v *= wide;
        u += skew * h * half;
        if (wave != 0) u += wave * std::sin(h * count * 3.14159265f - phase);
        if (noise != 0) {
            const float s = noise * Noise(SkV3{p.x, p.y, p.z} * size + SkV3{drift, drift * 0.7f, -drift * 0.9f});
            along += get(n, i) * s;
            u += get(n, j) * s;
            v += get(n, k) * s;
        }
        if (inflate != 0) { along += get(n, i) * inflate; u += get(n, j) * inflate; v += get(n, k) * inflate; }
        if (twist != 0) {
            const float a = twist * h / 2, c = std::cos(a), s = std::sin(a), x = u;
            u = c * x - s * v;
            v = s * x + c * v;
        }
        if (std::fabs(bend) > 1e-4f) {
            const float c = std::cos(turn), s = std::sin(turn);
            const float q = c * u + s * v, r = -s * u + c * v, radius = 2 * half * stretch / bend, a = along / radius;
            const float q2 = radius - (radius - q) * std::cos(a);
            along = (radius - q) * std::sin(a);
            u = c * q2 - s * r;
            v = s * q2 + c * r;
        }
        SkV3 out{0, 0, 0};
        const auto set = [&](int c, float value) { (c == 0 ? out.x : c == 1 ? out.y : out.z) = value; };
        set(i, along + get(mid, i));
        set(j, u + get(mid, j));
        set(k, v + get(mid, k));
        return out;
    }

    void run(const Model& m, std::vector<float>& places, std::vector<float>& normals) const {
        const size_t count_ = places.size() / 3;
        if (bends) {
            constexpr float e = 2e-3f;
            for (size_t i = 0; i < count_; i++) {
                const SkV3 p{places[i * 3], places[i * 3 + 1], places[i * 3 + 2]};
                SkV3 n{normals[i * 3], normals[i * 3 + 1], normals[i * 3 + 2]};
                const float length = n.length();
                n = length > 1e-6f ? n * (1 / length) : SkV3{0, 0, 1};
                const SkV3 side = (std::fabs(n.x) < 0.8f ? SkV3{1, 0, 0} : SkV3{0, 1, 0}).cross(n).normalize(), up = n.cross(side);
                const SkV3 to = at(p, n);
                if (!std::isfinite(to.x + to.y + to.z)) continue;
                const SkV3 a = at(p + side * e, n) - at(p - side * e, n), b = at(p + up * e, n) - at(p - up * e, n);
                SkV3 turned = a.cross(b);
                const float size_ = turned.length();
                if (size_ > 1e-12f) {
                    turned = turned * (1 / size_);
                    for (int c = 0; c < 3; c++) normals[i * 3 + (size_t)c] = c == 0 ? turned.x : c == 1 ? turned.y : turned.z;
                }
                places[i * 3] = to.x;
                places[i * 3 + 1] = to.y;
                places[i * 3 + 2] = to.z;
            }
        }
        if (explode <= 0 || m.triangles.size() != count_) return;
        for (size_t f = 0; f + 2 < count_; f += 3) {
            SkV3 corner[3], middle{0, 0, 0};
            for (int c = 0; c < 3; c++) { const size_t o = (f + (size_t)c) * 3; corner[c] = {places[o], places[o + 1], places[o + 2]}; middle = middle + corner[c] * (1 / 3.0f); }
            SkV3 way = (corner[1] - corner[0]).cross(corner[2] - corner[0]);
            way = way.length() > 1e-9f ? way.normalize() : SkV3{0, 0, 0};
            if (way.dot(SkV3{normals[f * 3], normals[f * 3 + 1], normals[f * 3 + 2]}) < 0) way = way * -1;
            const int id = (int)(f / 3);
            const float one = Hash(id, 7, 3), two = Hash(id, 11, 5), three = Hash(id, 13, 9);
            const SkV3 away = (way + middle * 0.6f + SkV3{one - 0.5f, two - 0.5f, three - 0.5f} * 0.7f) * (explode * (0.35f + 0.9f * one));
            const SkM44 spun = tumble == 0 ? SkM44() : SkM44::Rotate(SkV3{two - 0.5f, three - 0.5f, one - 0.3f}, tumble * (0.4f + two));
            for (int c = 0; c < 3; c++) {
                const size_t o = (f + (size_t)c) * 3;
                const SkV3 r = corner[c] - middle;
                const SkV4 q = spun.map(r.x, r.y, r.z, 0), n = spun.map(normals[o], normals[o + 1], normals[o + 2], 0);
                places[o] = middle.x + q.x + away.x;
                places[o + 1] = middle.y + q.y + away.y;
                places[o + 2] = middle.z + q.z + away.z;
                normals[o] = n.x;
                normals[o + 1] = n.y;
                normals[o + 2] = n.z;
            }
        }
    }
};

}
