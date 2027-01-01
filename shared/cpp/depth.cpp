#include "depth.h"
#include "scene.h"

#include <algorithm>
#include <cmath>

#include "include/core/SkBlender.h"
#include "include/core/SkCanvas.h"
#include "include/core/SkColorFilter.h"
#include "include/core/SkPath.h"
#include "include/core/SkSurface.h"
#include "include/core/SkVertices.h"
#include "include/effects/SkRuntimeEffect.h"

namespace am::depth {
namespace {

thread_local Pass* gActive = nullptr;

constexpr int kMaxPlanes = 64;
constexpr int kMaxParts = 64;
constexpr int kMaxSplits = 4096;
constexpr long kMaxPairs = 1L << 21;
constexpr size_t kMaxShapes = 1 << 16;
constexpr double kTolerance = 1e-4;

struct Vertex {
    SkPoint s;
    double q;
    SkV3 w;
};

struct Shape {
    double a = 0, b = 0, c = 0, q = 0;
    SkPoint at = {0, 0};
    SkRect bounds = SkRect::MakeEmpty();
    SkV3 eye = {0, 0, 0};
    float reach = 0, size = 0;
    int first = 0, count = 0, cost = 1;
    bool plane = false, splitter = false;

    double height(SkPoint p) const { return a * p.fX + b * p.fY + c; }
};

struct Fragment {
    int shape, first, count, cut, cuts, next;
    bool whole;
};

struct Node {
    double a, b, c;
    int shape, front, back, flat;
};

struct State {
    std::vector<Shape> shapes;
    std::vector<Vertex> vertices, scratch;
    std::vector<SkPoint> ring, other;
    std::vector<Fragment> fragments;
    std::vector<Node> nodes;
    std::vector<int> leaves, gather, pool;
    std::vector<std::pair<int, int>> work, sides;
    std::vector<Cut> cuts;
    int root = -1, parts = 0, splits = 0;
    bool broken = false, failed = false;
};

thread_local State gState;

bool Touch(const SkRect& a, const SkRect& b) {
    return a.fLeft <= b.fRight && b.fLeft <= a.fRight && a.fTop <= b.fBottom && b.fTop <= a.fBottom;
}

double Turn(SkPoint o, SkPoint a, SkPoint b) { return (double)(a.fX - o.fX) * (b.fY - o.fY) - (double)(a.fY - o.fY) * (b.fX - o.fX); }

double Winding(const State& st, const Shape& s) {
    double area = 0;
    for (int i = 0; i < s.count; i++) {
        const SkPoint a = st.vertices[s.first + i].s, b = st.vertices[s.first + (i + 1) % s.count].s;
        area += (double)a.fX * b.fY - (double)b.fX * a.fY;
    }
    return area >= 0 ? 1 : -1;
}

bool Within(const State& st, const Shape& p, SkPoint x) {
    const double wind = Winding(st, p);
    for (int i = 0; i < p.count; i++) {
        if (Turn(st.vertices[p.first + i].s, st.vertices[p.first + (i + 1) % p.count].s, x) * wind < 0) return false;
    }
    return true;
}

bool Near(const State& st, const Shape& p, SkPoint x, double reach) {
    if (Within(st, p, x)) return true;
    for (int i = 0; reach > 0 && i < p.count; i++) {
        const SkPoint a = st.vertices[p.first + i].s, b = st.vertices[p.first + (i + 1) % p.count].s;
        const double dx = (double)b.fX - a.fX, dy = (double)b.fY - a.fY, ex = (double)x.fX - a.fX, ey = (double)x.fY - a.fY, along = dx * dx + dy * dy;
        const double u = along > 0 ? std::clamp((ex * dx + ey * dy) / along, 0.0, 1.0) : 0;
        if (std::hypot(ex - dx * u, ey - dy * u) <= reach) return true;
    }
    return false;
}

bool Decides(const State& st, const Shape& p, const Shape& x) {
    if (Within(st, p, x.at)) return true;
    if (!Near(st, p, x.at, x.reach)) return false;
    if (p.a == 0 && p.b == 0) return true;
    const auto at = [&](int i) { return st.vertices[p.first + i % p.count].w; };
    SkV3 normal = {0, 0, 0};
    for (int i = 1; i + 1 < p.count; i++) normal += (at(i) - at(0)).cross(at(i + 1) - at(0));
    if (!(normal.length() > 0)) return false;
    normal = normal.normalize();
    const float off = normal.dot(x.eye - at(0));
    if (std::fabs(off) >= x.size) return true;
    const SkV3 foot = x.eye - normal * off;
    for (int i = 0; i < p.count; i++) {
        if (normal.dot((at(i + 1) - at(i)).cross(foot - at(i))) < 0) return false;
    }
    return true;
}

bool Overlap(State& st, const Shape& x, const Shape& p, double* lo, double* hi, double* scale) {
    st.ring.clear();
    for (int i = 0; i < x.count; i++) st.ring.push_back(st.vertices[x.first + i].s);
    const double wind = Winding(st, p);
    for (int i = 0; i < p.count && st.ring.size() >= 3; i++) {
        const SkPoint a = st.vertices[p.first + i].s, b = st.vertices[p.first + (i + 1) % p.count].s;
        st.other.clear();
        for (size_t k = 0; k < st.ring.size(); k++) {
            const SkPoint u = st.ring[k], v = st.ring[(k + 1) % st.ring.size()];
            const double du = Turn(a, b, u) * wind, dv = Turn(a, b, v) * wind;
            if (du >= 0) st.other.push_back(u);
            if ((du > 0 && dv < 0) || (du < 0 && dv > 0)) st.other.push_back(u + (v - u) * (float)(du / (du - dv)));
        }
        st.ring.swap(st.other);
    }
    if (st.ring.size() < 3) return false;
    *lo = INFINITY;
    *hi = -INFINITY;
    *scale = 0;
    for (const SkPoint o : st.ring) {
        const double under = p.height(o), e = x.height(o) - under;
        *lo = std::min(*lo, e);
        *hi = std::max(*hi, e);
        *scale = std::max(*scale, std::fabs(under));
    }
    return true;
}

bool Mark(State& st) {
    int planes = 0;
    for (const Shape& s : st.shapes) planes += s.plane;
    if (planes == 0 || planes > kMaxPlanes) return false;
    long pairs = 0;
    bool any = false;
    for (int p = 0; p < (int)st.shapes.size(); p++) {
        if (!st.shapes[p].plane) continue;
        for (int x = 0; x < (int)st.shapes.size() && !st.shapes[p].splitter; x++) {
            const Shape& P = st.shapes[p];
            const Shape& X = st.shapes[x];
            if (x == p || !(X.reach > 0 || Touch(P.bounds, X.bounds))) continue;
            if (++pairs > kMaxPairs) return false;
            double lo, hi, scale;
            if (X.count == 0) {
                if (!Decides(st, P, X)) continue;
                lo = hi = X.q - P.height(X.at);
                scale = std::max(std::fabs(X.q), std::fabs(P.height(X.at)));
            } else if (!Overlap(st, X, P, &lo, &hi, &scale)) {
                continue;
            }
            const double tolerance = kTolerance * scale;
            if (hi > tolerance && lo < -tolerance) {
                st.shapes[p].splitter = true;
                if (X.plane) st.shapes[x].splitter = true;
            } else if ((hi > tolerance || lo < -tolerance) && (hi > tolerance) != (x > p)) {
                st.shapes[p].splitter = true;
            }
        }
        any = any || st.shapes[p].splitter;
    }
    return any;
}

int NewLeaf(State& st) {
    st.leaves.push_back(-1);
    return ~(int)(st.leaves.size() - 1);
}

int Side(const State& st, const Fragment& f, const Node& n) {
    const Shape& s = st.shapes[f.shape];
    double lo = INFINITY, hi = -INFINITY, scale = 0;
    if (f.count == 0) {
        lo = hi = s.q - (n.a * s.at.fX + n.b * s.at.fY + n.c);
        scale = std::fabs(s.q);
    }
    for (int i = 0; i < f.count; i++) {
        const Vertex& v = st.vertices[f.first + i];
        const double e = v.q - (n.a * v.s.fX + n.b * v.s.fY + n.c);
        lo = std::min(lo, e);
        hi = std::max(hi, e);
        scale = std::max(scale, std::fabs(v.q));
    }
    const double tolerance = kTolerance * scale;
    if (hi <= tolerance && lo >= -tolerance) return 0;
    if (lo >= -tolerance) return 1;
    if (hi <= tolerance) return -1;
    return 2;
}

int Divide(State& st, int index, const Node& n, double tolerance, bool front) {
    const Fragment parent = st.fragments[index];
    const int first = (int)st.vertices.size();
    const int count = (int)st.scratch.size();
    for (int i = 0; i < count; i++) {
        const Vertex u = st.scratch[i], v = st.scratch[(i + 1) % count];
        double eu = u.q - (n.a * u.s.fX + n.b * u.s.fY + n.c), ev = v.q - (n.a * v.s.fX + n.b * v.s.fY + n.c);
        if (!front) {
            eu = -eu;
            ev = -ev;
        }
        if (eu >= -tolerance) st.vertices.push_back(u);
        if ((eu > tolerance && ev < -tolerance) || (eu < -tolerance && ev > tolerance)) {
            const double k = eu / (eu - ev);
            st.vertices.push_back({u.s + (v.s - u.s) * (float)k, u.q + (v.q - u.q) * k, u.w + (v.w - u.w) * (float)k});
        }
    }
    const int made = (int)st.vertices.size() - first;
    if (made < 3) {
        st.vertices.resize(first);
        return -1;
    }
    Fragment f{parent.shape, first, made, (int)st.cuts.size(), 0, -1, false};
    if (st.shapes[parent.shape].plane) {
        for (int i = 0; i < parent.cuts; i++) {
            const Cut kept = st.cuts[parent.cut + i];
            st.cuts.push_back(kept);
        }
        const Shape& s = st.shapes[parent.shape];
        const double a = s.a - n.a, b = s.b - n.b, c = s.c - n.c, length = std::hypot(a, b);
        st.cuts.push_back({(float)(a / length), (float)(b / length), (float)(c / length), front});
        f.cuts = parent.cuts + 1;
    }
    st.fragments.push_back(f);
    return (int)st.fragments.size() - 1;
}

int Centre(const State& st, const Fragment& f, const Node& n) {
    double e = 0;
    for (int i = 0; i < f.count; i++) {
        const Vertex& v = st.vertices[f.first + i];
        e += v.q - (n.a * v.s.fX + n.b * v.s.fY + n.c);
    }
    return e >= 0 ? 1 : -1;
}

Node NodeOf(const State& st, int f) {
    const Shape& s = st.shapes[st.fragments[f].shape];
    return {s.a, s.b, s.c, st.fragments[f].shape, -1, -1, -1};
}

int Cleave(State& st, int f, const Node& n, int* front, int* back) {
    if (const int side = Side(st, st.fragments[f], n); side != 2) return side;
    const Shape& s = st.shapes[st.fragments[f].shape];
    const double length = std::hypot(s.a - n.a, s.b - n.b);
    if (s.plane && (st.parts += s.cost) > kMaxParts) {
        st.failed = true;
        return 0;
    }
    if ((!s.plane && st.splits >= kMaxSplits) || !(length > 0) || !std::isfinite(length)) return Centre(st, st.fragments[f], n);
    if (!s.plane) st.splits++;
    const Fragment whole = st.fragments[f];
    double scale = 0;
    st.scratch.assign(st.vertices.begin() + whole.first, st.vertices.begin() + whole.first + whole.count);
    for (const Vertex& v : st.scratch) scale = std::max(scale, std::fabs(v.q));
    *front = Divide(st, f, n, kTolerance * scale, true);
    *back = Divide(st, f, n, kTolerance * scale, false);
    return 2;
}

int Build(State& st, int begin, int end) {
    if (begin == end || st.failed) return NewLeaf(st);
    int best = begin;
    long fewest = -1;
    for (int i = begin; i < end && fewest != 0; i++) {
        const Node n = NodeOf(st, st.pool[i]);
        long spans = 0;
        for (int j = begin; j < end && (fewest < 0 || spans < fewest); j++) spans += j != i && Side(st, st.fragments[st.pool[j]], n) == 2;
        if (fewest < 0 || spans < fewest) {
            fewest = spans;
            best = i;
        }
    }
    Node node = NodeOf(st, st.pool[best]);
    node.flat = st.pool[best];
    st.fragments[node.flat].next = -1;
    const int id = (int)st.nodes.size();
    st.nodes.push_back(node);
    st.sides.clear();
    for (int j = begin; j < end; j++) {
        if (j == best) continue;
        const int f = st.pool[j];
        int front = -1, back = -1;
        const int side = Cleave(st, f, node, &front, &back);
        if (st.failed) return NewLeaf(st);
        if (side == 0) {
            st.fragments[f].next = st.nodes[id].flat;
            st.nodes[id].flat = f;
        } else if (side == 2) {
            if (front >= 0) st.sides.push_back({front, 1});
            if (back >= 0) st.sides.push_back({back, 0});
        } else {
            st.sides.push_back({f, side > 0});
        }
    }
    const int frontBegin = (int)st.pool.size();
    for (const auto& [f, side] : st.sides) if (side) st.pool.push_back(f);
    const int backBegin = (int)st.pool.size();
    for (const auto& [f, side] : st.sides) if (!side) st.pool.push_back(f);
    const int backEnd = (int)st.pool.size();
    const int front = Build(st, frontBegin, backBegin);
    st.nodes[id].front = front;
    const int back = Build(st, backBegin, backEnd);
    st.nodes[id].back = back;
    return id;
}

bool Place(State& st, int fragment) {
    st.work.clear();
    st.work.push_back({fragment, st.root});
    while (!st.work.empty()) {
        const auto [f, ref] = st.work.back();
        st.work.pop_back();
        if (ref < 0) {
            st.fragments[f].next = st.leaves[~ref];
            st.leaves[~ref] = f;
            continue;
        }
        const Node n = st.nodes[ref];
        int front = -1, back = -1;
        int side = Cleave(st, f, n, &front, &back);
        if (st.failed) return false;
        if (side == 0) side = st.fragments[f].shape > n.shape ? 1 : -1;
        if (side == 2) {
            if (front >= 0) st.work.push_back({front, n.front});
            if (back >= 0) st.work.push_back({back, n.back});
            continue;
        }
        st.work.push_back({f, side > 0 ? n.front : n.back});
    }
    return true;
}

void Gather(State& st, int head, Order* order) {
    st.gather.clear();
    for (int f = head; f >= 0; f = st.fragments[f].next) st.gather.push_back(f);
    std::sort(st.gather.begin(), st.gather.end(), [&](int a, int b) {
        const int sa = st.fragments[a].shape, sb = st.fragments[b].shape;
        return sa != sb ? sa < sb : a < b;
    });
    for (int index : st.gather) {
        const Fragment& f = st.fragments[index];
        Part part;
        part.shape = f.shape;
        part.cut = (int)order->cuts.size();
        part.cuts = f.cuts;
        order->cuts.insert(order->cuts.end(), st.cuts.begin() + f.cut, st.cuts.begin() + f.cut + f.cuts);
        if (!f.whole && !st.shapes[f.shape].plane && f.count >= 3) {
            part.vertex = (int)order->weights.size();
            part.vertices = f.count;
            for (int i = 0; i < f.count; i++) order->weights.push_back(st.vertices[f.first + i].w);
        }
        order->parts.push_back(part);
    }
}

void Emit(State& st, int ref, Order* order) {
    if (ref < 0) return Gather(st, st.leaves[~ref], order);
    const Node n = st.nodes[ref];
    Emit(st, n.back, order);
    Gather(st, n.flat, order);
    Emit(st, n.front, order);
}

void Add(State& st, Shape s, const SkPoint* points, const double* q, int count) {
    s.first = (int)st.vertices.size();
    s.count = count;
    s.bounds = count ? SkRect::MakeLTRB(points[0].fX, points[0].fY, points[0].fX, points[0].fY) : SkRect::MakeLTRB(s.at.fX, s.at.fY, s.at.fX, s.at.fY);
    for (int i = 0; i < count; i++) {
        st.vertices.push_back({points[i], q[i], {i == 0 ? 1.0f : 0.0f, i == 1 ? 1.0f : 0.0f, i == 2 ? 1.0f : 0.0f}});
        s.bounds = SkRect::MakeLTRB(std::min(s.bounds.fLeft, points[i].fX), std::min(s.bounds.fTop, points[i].fY),
                                    std::max(s.bounds.fRight, points[i].fX), std::max(s.bounds.fBottom, points[i].fY));
        if (!points[i].isFinite() || !std::isfinite(q[i])) st.broken = true;
    }
    if (!std::isfinite(s.a) || !std::isfinite(s.b) || !std::isfinite(s.c) || !std::isfinite(s.q) || !s.at.isFinite()) st.broken = true;
    st.shapes.push_back(s);
}

}

double Flat::nearness(float depth) const {
    if (!std::isfinite(depth)) return depth;
    return orthographic ? -depth / focal : focal / std::max(depth, 1e-3f);
}

void Begin() {
    State& st = gState;
    st.shapes.clear();
    st.vertices.clear();
    st.broken = false;
}

void AddPoint(SkPoint at, double q) {
    Shape s;
    s.at = at;
    s.q = q;
    Add(gState, s, nullptr, nullptr, 0);
}

void AddPlane(const Flat& flat) {
    Shape s;
    s.at = flat.at;
    s.q = flat.q;
    if (!flat.valid || flat.count < 3) {
        s.eye = flat.eye[0];
        s.reach = flat.reach;
        s.size = flat.size;
        return Add(gState, s, nullptr, nullptr, 0);
    }
    s.a = flat.plane[0];
    s.b = flat.plane[1];
    s.c = flat.plane[2];
    s.plane = true;
    s.cost = std::max(flat.cost, 1);
    double q[8];
    for (int i = 0; i < flat.count; i++) q[i] = s.height(flat.corners[i]);
    Add(gState, s, flat.corners.data(), q, flat.count);
    for (int i = 0; i < flat.count; i++) gState.vertices[gState.vertices.size() - flat.count + i].w = flat.eye[i];
}

void AddTriangle(const SkPoint p[3], const double q[3]) {
    const double x1 = p[1].fX - p[0].fX, y1 = p[1].fY - p[0].fY, x2 = p[2].fX - p[0].fX, y2 = p[2].fY - p[0].fY;
    const double det = x1 * y2 - y1 * x2, e1 = q[1] - q[0], e2 = q[2] - q[0];
    Shape s;
    s.at = {(p[0].fX + p[1].fX + p[2].fX) / 3, (p[0].fY + p[1].fY + p[2].fY) / 3};
    s.q = (q[0] + q[1] + q[2]) / 3;
    if (!(std::fabs(det) > 1e-6)) return Add(gState, s, nullptr, nullptr, 0);
    s.a = (e1 * y2 - y1 * e2) / det;
    s.b = (x1 * e2 - e1 * x2) / det;
    s.c = q[0] - s.a * p[0].fX - s.b * p[0].fY;
    Add(gState, s, p, q, 3);
}

bool Solve(Order* order) {
    State& st = gState;
    order->parts.clear();
    order->cuts.clear();
    order->weights.clear();
    for (Shape& s : st.shapes) s.splitter = false;
    if (st.broken || !Mark(st)) return false;
    st.nodes.clear();
    st.leaves.clear();
    st.fragments.clear();
    st.cuts.clear();
    st.pool.clear();
    st.parts = st.splits = 0;
    st.failed = false;
    for (int i = 0; i < (int)st.shapes.size(); i++) {
        st.fragments.push_back({i, st.shapes[i].first, st.shapes[i].count, 0, 0, -1, true});
        if (st.shapes[i].splitter) st.pool.push_back(i);
    }
    st.root = Build(st, 0, (int)st.pool.size());
    if (st.failed) return false;
    for (int i = 0; i < (int)st.shapes.size(); i++) {
        if (!st.shapes[i].splitter && !Place(st, i)) return false;
    }
    Emit(st, st.root, order);
    return true;
}

bool Inside(const std::vector<Cut>& cuts, SkPoint p) {
    for (const Cut& c : cuts) {
        if ((c.a * p.fX + c.b * p.fY + c.c >= 0) != c.front) return false;
    }
    return true;
}

void Clip(SkCanvas* canvas, const Cut* cuts, int count) {
    thread_local std::vector<SkPoint> ring, kept;
    const SkMatrix m = canvas->getTotalMatrix();
    const float scale = m.hasPerspective() ? 0 : m.getMinScale(), pixel = scale > 0 ? 1 / scale : 1;
    const SkRect area = canvas->getLocalClipBounds().makeOutset(pixel * 2, pixel * 2);
    ring.assign({{area.fLeft, area.fTop}, {area.fRight, area.fTop}, {area.fRight, area.fBottom}, {area.fLeft, area.fBottom}});
    for (int k = 0; k < count && ring.size() >= 3; k++) {
        const Cut& c = cuts[k];
        const double sign = c.front ? 1 : -1, offset = c.front ? c.c : pixel - c.c;
        kept.clear();
        for (size_t i = 0; i < ring.size(); i++) {
            const SkPoint u = ring[i], v = ring[(i + 1) % ring.size()];
            const double eu = sign * (c.a * u.fX + c.b * u.fY) + offset, ev = sign * (c.a * v.fX + c.b * v.fY) + offset;
            if (eu >= 0) kept.push_back(u);
            if ((eu > 0 && ev < 0) || (eu < 0 && ev > 0)) kept.push_back(u + (v - u) * (float)(eu / (eu - ev)));
        }
        ring.swap(kept);
    }
    canvas->clipPath(SkPath::Polygon({ring.data(), ring.size() >= 3 ? ring.size() : 0}, true), SkClipOp::kIntersect, true);
}

Pass* Active() { return gActive; }

Scope::Scope(Pass* pass) : fPrevious(gActive) { gActive = pass; }

Scope::~Scope() { gActive = fPrevious; }

int Pass::add(const SkMatrix& matrix, const SkPaint& paint) {
    sources.emplace_back();
    sources.back().matrix = matrix;
    sources.back().paint = paint;
    sources.back().flat = flat;
    sources.back().owner = target;
    return (int)sources.size() - 1;
}

void Pass::triangle(int source, const SkPoint p[3], const SkPoint uv[3], const SkColor color[3], float at, const float* depths) {
    Source& s = sources[source];
    items.push_back({at, source, (int)s.positions.size() / 3});
    s.positions.insert(s.positions.end(), p, p + 3);
    s.colors.insert(s.colors.end(), color, color + 3);
    if (uv) s.uvs.insert(s.uvs.end(), uv, uv + 3);
    if (depths) s.depths.insert(s.depths.end(), depths, depths + 3);
    else s.depths.insert(s.depths.end(), 3, at);
}

void Pass::sprite(int source, const SkRSXform& xform, const SkRect& cell, SkColor color, float at) {
    Source& s = sources[source];
    items.push_back({at, source, (int)s.xforms.size()});
    s.xforms.push_back(xform);
    s.cells.push_back(cell);
    s.colors.push_back(color);
}

void Pass::picture(sk_sp<SkPicture> recorded, const SkMatrix& matrix, float at) {
    if (!recorded) return;
    const int s = add(matrix, look);
    sources[s].picture = std::move(recorded);
    items.push_back({at, s, 0});
}

void Pass::whole(std::function<void(SkCanvas*)> draw, float at, const Flat& surface) {
    const int s = add(SkMatrix::I(), SkPaint());
    sources[s].whole = std::move(draw);
    sources[s].flat = surface;
    items.push_back({at, s, 0});
}

SkPaint Pass::styled(SkPaint paint) const {
    if (!look.isSrcOver()) paint.setBlender(look.refBlender());
    return paint;
}

namespace {

bool Arrange(const Pass& pass, SkCanvas* canvas, Order* order) {
    if (pass.items.size() > kMaxShapes) return false;
    if (std::none_of(pass.sources.begin(), pass.sources.end(), [](const Source& s) { return (s.whole || s.picture) && s.flat.valid && s.flat.count >= 3; })) return false;
    const SkMatrix base = canvas->getTotalMatrix();
    SkMatrix inverse;
    if (base.hasPerspective() || !base.invert(&inverse)) return false;
    Begin();
    for (const Item& item : pass.items) {
        const Source& s = pass.sources[item.source];
        if (!s.flat.valid) return false;
        if (s.whole || s.picture) {
            AddPlane(s.flat);
            continue;
        }
        const SkMatrix m = SkMatrix::Concat(inverse, s.matrix);
        if (m.hasPerspective()) return false;
        if (!s.xforms.empty()) {
            const SkRSXform& x = s.xforms[item.index];
            const SkRect& cell = s.cells[item.index];
            const float cx = cell.width() / 2, cy = cell.height() / 2;
            AddPoint(m.mapPoint({x.fSCos * cx - x.fSSin * cy + x.fTx, x.fSSin * cx + x.fSCos * cy + x.fTy}), s.flat.nearness(item.depth));
            continue;
        }
        const int k = item.index * 3;
        SkPoint p[3];
        double q[3];
        for (int i = 0; i < 3; i++) {
            p[i] = m.mapPoint(s.positions[k + i]);
            q[i] = s.flat.nearness(s.depths[k + i]);
        }
        AddTriangle(p, q);
    }
    return Solve(order);
}

SkColor Blend(const SkColor c[3], SkV3 w) {
    const auto channel = [&](int shift) {
        const float v = ((c[0] >> shift) & 0xff) * w.x + ((c[1] >> shift) & 0xff) * w.y + ((c[2] >> shift) & 0xff) * w.z;
        return (SkColor)std::clamp((int)std::lround(v), 0, 255) << shift;
    };
    return channel(24) | channel(16) | channel(8) | channel(0);
}

}

namespace {

sk_sp<SkRuntimeEffect> Made(const char* code) {
    auto [effect, error] = SkRuntimeEffect::MakeForShader(SkString(code));
    if (!effect) SkDebugf("depth shader: %s\n", error.c_str());
    return effect;
}

constexpr char kNearShader[] = R"(
    uniform float2 about;
    half4 main(float2 p) {
        float x = (p.x - about.x) * about.y, u = clamp(0.5 + 0.5 * x / (1 + abs(x)), 0.001, 0.999) * 1024;
        return half4(floor(u) / 1024, fract(u), 0, 1);
    }
)";

constexpr char kMergeShader[] = R"(
    uniform shader color;
    uniform shader own;
    uniform shader held;
    uniform float over;
    uniform float keep;
    uniform float added;
    uniform float2 about;
    uniform float3 lens;
    uniform float4 haze;
    uniform float2 reach;
    half4 main(float2 p) {
        half4 c = color.eval(p);
        if (c.a <= keep) return half4(0);
        float2 a = float2(own.eval(p).rg), b = float2(held.eval(p).rg);
        bool nearer = (a.x - b.x) * 1024 + (a.y - b.y) >= -0.02;
        if (nearer != (over > 0.5)) return half4(0);
        if (keep > 0) return half4(half2(a), 0, 1);
        if (haze.a > 0) {
            float u = (a.x + a.y / 1024) * 2 - 1, q = u / (1 - min(abs(u), 0.9999)) / about.y + about.x;
            float far = lens.z > 0 ? -q * lens.x : lens.x / max(q, 1e-9);
            float part = haze.a * (reach.y > reach.x ? clamp((far - reach.x) / (reach.y - reach.x), 0, 1) : step(reach.x, far));
            float3 seen = pow(max(float3(c.rgb) / c.a, 0), float3(2.2)), fog = pow(haze.rgb, float3(2.2));
            c.rgb = added > 0 ? c.rgb * half(1 - part) : half3(pow(mix(seen, fog, part), float3(1 / 2.2))) * c.a;
        }
        return added > 0 ? half4(c.rgb, 0) : c;
    }
)";

}

bool Pass::buffered(SkCanvas* canvas) const {
    const Layer* first = nullptr;
    bool models = false, several = false, full = false, hazy = false;
    for (const Source& s : sources) {
        if (s.reads || !s.xforms.empty() || !(s.paint.isSrcOver() || s.sprites) || !s.flat.valid) return false;
        models = models || !s.positions.empty();
        full = full || s.whole || s.picture;
        several = several || (first && s.owner != first) || s.whole;
        hazy = hazy || (s.owner && s.owner->sight.haze.color.fA > 0);
        first = first ? first : s.owner;
    }
    if (!models || !(several || hazy)) return false;
    static const sk_sp<SkRuntimeEffect> nearest = Made(kNearShader), merge = Made(kMergeShader);
    if (!nearest || !merge) return false;
    const SkMatrix base = canvas->getTotalMatrix();
    if (base.hasPerspective()) return false;

    std::vector<SkRect> spread(sources.size(), SkRect::MakeEmpty());
    std::vector<float> depths;
    SkRect bounds = SkRect::MakeEmpty();
    const SkIRect clip = canvas->getDeviceClipBounds();
    for (size_t k = 0; k < sources.size(); k++) {
        const Source& s = sources[k];
        if (s.positions.empty()) {
            spread[k] = SkRect::Make(clip);
            depths.push_back((float)s.flat.q);
        } else {
            if (s.matrix.hasPerspective()) return false;
            spread[k] = s.matrix.mapRect(SkRect::BoundsOrEmpty({s.positions.data(), s.positions.size()}));
            for (size_t i = 0; i < s.depths.size(); i += std::max<size_t>(1, s.depths.size() / 64)) depths.push_back((float)s.flat.nearness(s.depths[i]));
        }
        if (!spread[k].isFinite()) return false;
        bounds.join(spread[k]);
    }
    SkIRect area = bounds.roundOut();
    if (full) area = clip;
    if (!area.intersect(clip) || depths.empty()) return true;
    std::nth_element(depths.begin(), depths.begin() + depths.size() / 2, depths.end());
    const float middle = depths[depths.size() / 2];
    float gap = 0;
    for (const float d : depths) if (std::isfinite(d)) gap += std::min(std::fabs(d - middle), 1e6f) / depths.size();
    const SkV2 about{std::isfinite(middle) ? middle : 0, 1 / std::max(gap, 1e-6f)};

    SkCanvas* const target = Shifted::Target(canvas);
    const bool gpu = target->recordingContext() || target->recorder();
    const float pixels = (float)area.width() * (float)area.height();
    const float fine = pixels <= (gpu ? (SmallDevice() || FastShutterBlur() || Solids().light ? 5e5f : 2.3e6f) : 3e6f) ? 2 : 1;
    const auto make = [&](const SkIRect& box, bool color) {
        sk_sp<SkSurface> surface;
        for (const SkColorType type : {kR16G16_float_SkColorType, kRGBA_F16_SkColorType}) {
            const SkImageInfo info = SkImageInfo::Make(box.width() * (int)fine, box.height() * (int)fine, color ? kN32_SkColorType : type,
                                                       color || type == kRGBA_F16_SkColorType ? kPremul_SkAlphaType : kOpaque_SkAlphaType, SkColorSpace::MakeSRGB());
            surface = target->makeSurface(info);
            if (!surface && !gpu) surface = SkSurfaces::Raster(info);
            if (surface || color) break;
        }
        if (surface) surface->getCanvas()->clear(color ? SK_ColorTRANSPARENT : SK_ColorBLACK);
        if (surface) surface->getCanvas()->scale(fine, fine);
        if (surface) surface->getCanvas()->translate(-box.left(), -box.top());
        return surface;
    };
    const auto shown = [&](SkSurface* surface, const SkIRect& box) {
        const sk_sp<SkImage> image = !gpu || target->recordingContext() ? surface->makeImageSnapshot() : surface->makeTemporaryImage();
        return image ? image->makeRawShader(SkTileMode::kDecal, SkTileMode::kDecal, SkSamplingOptions(), SkMatrix::Translate(box.left(), box.top()).preScale(1 / fine, 1 / fine)) : nullptr;
    };
    const sk_sp<SkSurface> colors = make(area, true), nears = make(area, false);
    if (!colors || !nears) return false;

    std::vector<std::vector<int>> faces(sources.size());
    for (const Item& item : items) faces[(size_t)item.source].push_back(item.index);
    // things that hide others come first; sprites follow, far ones before near ones, in slices of their own depth
    struct Step { size_t source; std::vector<int> faces; float far; };
    std::vector<Step> steps;
    for (size_t k = 0; k < sources.size(); k++) {
        if (!sources[k].sprites) { steps.push_back({k, std::move(faces[k]), 0}); continue; }
        const Source& s = sources[k];
        std::vector<int>& list = faces[k];
        const auto depthOf = [&](int f) { return s.depths[(size_t)f * 3] + s.depths[(size_t)f * 3 + 1] + s.depths[(size_t)f * 3 + 2]; };
        std::stable_sort(list.begin(), list.end(), [&](int a, int b) { return depthOf(a) > depthOf(b); });
        const size_t slices = std::clamp<size_t>(list.size() / 16, 1, 8), each = (list.size() + slices - 1) / slices;
        for (size_t start = 0; start < list.size(); start += each) {
            const size_t end = std::min(start + each, list.size());
            steps.push_back({k, std::vector<int>(list.begin() + (long)start, list.begin() + (long)end), depthOf(list[(start + end) / 2])});
        }
    }
    // a floor that only shows shadows hides nothing: it goes over the solid things and under the sprites
    const auto shade = [](const Source& s) { return s.owner && s.owner->shadowOnly; };
    std::stable_sort(steps.begin(), steps.end(), [&](const Step& a, const Step& b) {
        const auto rank = [&](const Source& s) { return s.sprites ? 2 : shade(s) ? 1 : 0; };
        const int x = rank(sources[a.source]), y = rank(sources[b.source]);
        return x != y ? x < y : x == 2 && a.far > b.far;
    });
    for (const Step& step : steps) {
        const size_t k = step.source;
        const Source& s = sources[k];
        if (s.sprites && step.faces.empty()) continue;
        SkIRect box = spread[k].roundOut();
        if (s.sprites) {
            SkRect slice = SkRect::MakeEmpty();
            for (size_t i = 0; i < step.faces.size(); i++) {
                const SkRect one = s.matrix.mapRect(SkRect::BoundsOrEmpty({&s.positions[(size_t)step.faces[i] * 3], 3}));
                slice = i == 0 ? one : SkRect::MakeLTRB(std::min(slice.fLeft, one.fLeft), std::min(slice.fTop, one.fTop), std::max(slice.fRight, one.fRight), std::max(slice.fBottom, one.fBottom));
            }
            box = slice.roundOut();
        }
        if (!box.intersect(area)) continue;
        SolidLoad((uint64_t)box.width() * (uint64_t)box.height() * (uint64_t)(fine * fine) * (s.screen ? 8 : 12) + step.faces.size() * 3 * (s.screen ? 32 : 80));
        const sk_sp<SkSurface> own = make(box, false);
        if (!own) return false;
        SkPaint mark;
        SkRuntimeEffectBuilder code(nearest);
        code.uniform("about") = about;
        sk_sp<SkShader> look;
        if (s.positions.empty()) {
            const sk_sp<SkSurface> drawn = make(box, true);
            if (!drawn) return false;
            SkCanvas* const to = drawn->getCanvas();
            if (s.whole) {
                to->concat(base);
                s.whole(to);
            } else {
                to->concat(s.matrix);
                to->drawPicture(s.picture.get(), nullptr, s.paint.getAlphaf() >= 1 ? nullptr : &s.paint);
            }
            look = shown(drawn.get(), box);
            const bool sloped = s.flat.count >= 3 && s.whole;
            SkMatrix inverse;
            if (!base.invert(&inverse)) return false;
            const SkRect all = SkRect::Make(box);
            SkPoint corners[4], at[4];
            all.toQuad(corners);
            for (int i = 0; i < 4; i++) {
                const SkPoint p = inverse.mapPoint(corners[i]);
                at[i] = {(float)(sloped ? s.flat.plane[0] * p.fX + s.flat.plane[1] * p.fY + s.flat.plane[2] : s.flat.q), 0};
            }
            const SkPoint positions[6] = {corners[0], corners[1], corners[2], corners[0], corners[2], corners[3]}, places[6] = {at[0], at[1], at[2], at[0], at[2], at[3]};
            mark.setShader(code.makeShader());
            own->getCanvas()->drawVertices(SkVertices::MakeCopy(SkVertices::kTriangles_VertexMode, 6, positions, places, nullptr), SkBlendMode::kModulate, mark);
        } else {
            const std::vector<int>& list = step.faces;
            SkVertices::Builder builder(SkVertices::kTriangles_VertexMode, (int)list.size() * 3, 0, SkVertices::kHasTexCoords_BuilderFlag);
            if (!builder.isValid()) return false;
            int out = 0;
            for (const int f : list) for (int i = 0; i < 3; i++, out++) {
                builder.positions()[out] = s.matrix.mapPoint(s.positions[(size_t)(f * 3 + i)]);
                builder.texCoords()[out] = {(float)s.flat.nearness(s.depths[(size_t)(f * 3 + i)]), 0};
            }
            mark.setShader(code.makeShader());
            own->getCanvas()->drawVertices(builder.detach(), SkBlendMode::kModulate, mark);
            if (s.screen && s.matrix.isIdentity() && s.paint.getAlphaf() >= 1 && s.paint.getShader()) {
                look = s.paint.refShader();
            } else {
                const sk_sp<SkSurface> drawn = make(box, true);
                if (!drawn) return false;
                SkCanvas* const to = drawn->getCanvas();
                to->concat(s.matrix);
                const bool textured = !s.uvs.empty();
                SkVertices::Builder faced(SkVertices::kTriangles_VertexMode, (int)list.size() * 3, 0,
                                          SkVertices::kHasColors_BuilderFlag | (textured ? SkVertices::kHasTexCoords_BuilderFlag : 0));
                if (!faced.isValid()) return false;
                int next = 0;
                for (const int f : list) {
                    std::copy_n(&s.positions[(size_t)f * 3], 3, faced.positions() + next);
                    std::copy_n(&s.colors[(size_t)f * 3], 3, faced.colors() + next);
                    if (textured) std::copy_n(&s.uvs[(size_t)f * 3], 3, faced.texCoords() + next);
                    next += 3;
                }
                to->drawVertices(faced.detach(), s.mode, s.paint);
                look = shown(drawn.get(), box);
            }
        }
        // a copy, since the near image is written again below
        const sk_sp<SkImage> before = nears->makeImageSnapshot(SkIRect::MakeXYWH((box.left() - area.left()) * (int)fine, (box.top() - area.top()) * (int)fine, box.width() * (int)fine, box.height() * (int)fine));
        const sk_sp<SkShader> mine = shown(own.get(), box);
        const sk_sp<SkShader> held = before ? before->makeRawShader(SkTileMode::kDecal, SkTileMode::kDecal, SkSamplingOptions(), SkMatrix::Translate(box.left(), box.top()).preScale(1 / fine, 1 / fine)) : nullptr;
        if (!look || !mine || !held) return false;
        SkRuntimeEffectBuilder b(merge);
        b.child("color") = look;
        b.child("own") = mine;
        b.child("held") = held;
        const Haze haze = s.owner ? s.owner->sight.haze : Haze();
        b.uniform("about") = about;
        b.uniform("lens") = SkV3{s.flat.focal, 0, s.flat.orthographic ? 1.0f : 0.0f};
        b.uniform("haze") = SkV4{haze.color.fR, haze.color.fG, haze.color.fB, haze.color.fA};
        b.uniform("reach") = SkV2{haze.near, haze.far};
        SkPaint paint;
        b.uniform("added") = s.sprites == 2 ? 1.0f : 0.0f;
        for (const bool over : {true, false}) {
            if (!over && s.sprites) continue;
            b.uniform("over") = over ? 1.0f : 0.0f;
            b.uniform("keep") = 0.0f;
            paint.setShader(b.makeShader());
            paint.setBlendMode(s.sprites == 2 ? SkBlendMode::kPlus : over ? SkBlendMode::kSrcOver : SkBlendMode::kDstOver);
            colors->getCanvas()->drawRect(SkRect::Make(box), paint);
        }
        if (s.sprites || shade(s)) continue;
        b.uniform("over") = 1.0f;
        b.uniform("keep") = 0.5f;
        paint.setShader(b.makeShader());
        paint.setBlendMode(SkBlendMode::kSrcOver);
        nears->getCanvas()->drawRect(SkRect::Make(box), paint);
    }
    const sk_sp<SkImage> image = !gpu || target->recordingContext() ? colors->makeImageSnapshot() : colors->makeTemporaryImage();
    if (!image) return false;
    canvas->save();
    canvas->resetMatrix();
    canvas->drawImageRect(image, SkRect::Make(area), SkSamplingOptions(fine > 1 ? SkFilterMode::kLinear : SkFilterMode::kNearest));
    canvas->restore();
    return true;
}

void Pass::draw(SkCanvas* canvas) {
    if (buffered(canvas)) return;
    for (Item& item : items) {
        if (!std::isfinite(item.depth)) item.depth = -INFINITY;
    }
    std::stable_sort(items.begin(), items.end(), [](const Item& a, const Item& b) { return a.depth > b.depth; });
    Order order;
    const bool arranged = Arrange(*this, canvas, &order);
    const size_t count = arranged ? order.parts.size() : items.size();
    const auto itemAt = [&](size_t k) -> const Item& { return items[arranged ? order.parts[k].shape : k]; };
    const auto clip = [&](size_t k) {
        if (arranged && order.parts[k].cuts) Clip(canvas, order.cuts.data() + order.parts[k].cut, order.parts[k].cuts);
    };
    std::vector<SkRSXform> xforms;
    std::vector<SkRect> cells;
    std::vector<SkColor> colors;
    for (size_t start = 0, end; start < count; start = end) {
        const Source& s = sources[itemAt(start).source];
        for (end = start + 1; end < count && itemAt(end).source == itemAt(start).source; end++) {}
        if (s.whole) {
            for (size_t k = start; k < end; k++) {
                canvas->save();
                clip(k);
                s.whole(canvas);
                canvas->restore();
            }
            continue;
        }
        if (s.picture) {
            const bool plain = s.paint.isSrcOver() && s.paint.getAlphaf() >= 1;
            for (size_t k = start; k < end; k++) {
                canvas->save();
                clip(k);
                canvas->setMatrix(s.matrix);
                canvas->drawPicture(s.picture.get(), nullptr, plain ? nullptr : &s.paint);
                canvas->restore();
            }
            continue;
        }
        SkPaint paint = s.paint;
        if (s.owner && s.owner->sight.haze.color.fA > 0) {
            const SkColor4f c = s.owner->sight.haze.color;
            const float part = s.owner->sight.haze.at(s.owner->sight.depth), left = 1 - part;
            const float mixed[20] = {left, 0, 0, 0, c.fR * part, 0, left, 0, 0, c.fG * part, 0, 0, left, 0, c.fB * part, 0, 0, 0, 1, 0};
            paint.setColorFilter(SkColorFilters::Matrix(mixed));
        }
        canvas->save();
        canvas->setMatrix(s.matrix);
        if (!s.xforms.empty()) {
            xforms.clear();
            cells.clear();
            colors.clear();
            for (size_t i = start; i < end; i++) {
                const int k = itemAt(i).index;
                xforms.push_back(s.xforms[k]);
                cells.push_back(s.cells[k]);
                colors.push_back(s.colors[k]);
            }
            canvas->drawAtlas(s.sprite.get(), xforms, cells, colors, SkBlendMode::kModulate, s.sampling, nullptr, &paint);
        } else {
            int n = 0;
            for (size_t i = start; i < end; i++) n += arranged && order.parts[i].vertices ? order.parts[i].vertices - 2 : 1;
            const bool textured = !s.uvs.empty();
            SkVertices::Builder builder(SkVertices::kTriangles_VertexMode, n * 3, 0,
                                        SkVertices::kHasColors_BuilderFlag | (textured ? SkVertices::kHasTexCoords_BuilderFlag : 0));
            if (n > 0 && builder.isValid()) {
                int out = 0;
                for (size_t i = start; i < end; i++) {
                    const int k = itemAt(i).index * 3;
                    const Part* part = arranged && order.parts[i].vertices ? &order.parts[i] : nullptr;
                    if (!part) {
                        std::copy_n(&s.positions[k], 3, builder.positions() + out);
                        std::copy_n(&s.colors[k], 3, builder.colors() + out);
                        if (textured) std::copy_n(&s.uvs[k], 3, builder.texCoords() + out);
                        out += 3;
                        continue;
                    }
                    const auto put = [&](SkV3 w) {
                        const SkPoint* p = &s.positions[k];
                        builder.positions()[out] = {p[0].fX * w.x + p[1].fX * w.y + p[2].fX * w.z, p[0].fY * w.x + p[1].fY * w.y + p[2].fY * w.z};
                        builder.colors()[out] = Blend(&s.colors[k], w);
                        if (textured) {
                            const SkPoint* uv = &s.uvs[k];
                            builder.texCoords()[out] = {uv[0].fX * w.x + uv[1].fX * w.y + uv[2].fX * w.z, uv[0].fY * w.x + uv[1].fY * w.y + uv[2].fY * w.z};
                        }
                        out++;
                    };
                    const SkV3* w = &order.weights[part->vertex];
                    for (int j = 1; j + 1 < part->vertices; j++) {
                        put(w[0]);
                        put(w[j]);
                        put(w[j + 1]);
                    }
                }
                canvas->drawVertices(builder.detach(), s.mode, paint);
            }
        }
        canvas->restore();
    }
}

}
