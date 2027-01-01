#pragma once

#include "audio_dsp.h"

namespace dsp {

/** what every effect here shares: two channels, interleaved, with settings that glide instead of jumping */
struct Base {
protected:
    double sampleRate_ = 48000.0;
    int rampSamples_ = 720;
    bool prepared_ = false;
    void start(double sampleRate) noexcept;
};

struct Chorus : Base {
    struct Params { float rateHz = 0.8f, depth = 0.5f, width = 1.0f; } params;
    void prepare(double sampleRate, int maxBlock);
    void reset() noexcept;
    void process(float* data, int frames) noexcept;
private:
    std::array<double, 3> phases_{};
    detail::StereoBuffer buffer_;
    std::array<detail::Ramp, 3> controls_;
    void configure(int samples) noexcept;
};

struct Flanger : Base {
    struct Params { float rateHz = 0.3f, depth = 0.6f, feedback = 0.5f; } params;
    void prepare(double sampleRate, int maxBlock);
    void reset() noexcept;
    void process(float* data, int frames) noexcept;
private:
    double phase_ = 0.0;
    detail::StereoBuffer buffer_;
    std::array<detail::Ramp, 3> controls_;
    void configure(int samples) noexcept;
};

struct Phaser : Base {
    struct Params { float rateHz = 0.4f, depth = 0.7f, feedback = 0.4f; } params;
    void prepare(double sampleRate, int maxBlock);
    void reset() noexcept;
    void process(float* data, int frames) noexcept;
private:
    double phase_ = 0.0;
    std::array<std::array<double, 6>, 2> in_{}, out_{};
    std::array<double, 2> last_{};
    std::array<detail::Ramp, 3> controls_;
    void configure(int samples) noexcept;
};

struct Tremolo : Base {
    struct Params { float rateHz = 5.0f, depth = 0.6f; bool chopped = false, sides = false; } params;
    void prepare(double sampleRate, int maxBlock);
    void reset() noexcept;
    void process(float* data, int frames) noexcept;
private:
    double phase_ = 0.0;
    std::array<double, 2> level_{{1.0, 1.0}};
    std::array<detail::Ramp, 2> controls_;
    void configure(int samples) noexcept;
};

struct Crusher : Base {
    struct Params { float bits = 8.0f, rateHz = 11025.0f; } params;
    void prepare(double sampleRate, int maxBlock);
    void reset() noexcept;
    void process(float* data, int frames) noexcept;
private:
    double phase_ = 1.0;
    std::array<double, 2> held_{};
    std::array<detail::Ramp, 2> controls_;
    void configure(int samples) noexcept;
};

struct Width : Base {
    struct Params { float width = 1.5f; } params;
    void prepare(double sampleRate, int maxBlock);
    void reset() noexcept;
    void process(float* data, int frames) noexcept;
private:
    detail::Ramp width_;
    void configure(int samples) noexcept;
};

struct VocalCut : Base {
    struct Params { float amount = 1.0f, bassHz = 160.0f; } params;
    void prepare(double sampleRate, int maxBlock);
    void reset() noexcept;
    void process(float* data, int frames) noexcept;
private:
    detail::Ramp amount_;
    std::array<detail::Biquad, 2> low_;
    void configure(int samples) noexcept;
};

struct Wah : Base {
    struct Params { float rateHz = 1.5f, depth = 0.7f, resonance = 4.0f; } params;
    void prepare(double sampleRate, int maxBlock);
    void reset() noexcept;
    void process(float* data, int frames) noexcept;
private:
    double phase_ = 0.0;
    std::array<std::array<double, 2>, 2> state_{};
    std::array<detail::Ramp, 3> controls_;
    void configure(int samples) noexcept;
};

struct Vinyl : Base {
    struct Params { float wow = 0.3f, crackle = 0.4f, hiss = 0.2f, age = 0.5f; } params;
    void prepare(double sampleRate, int maxBlock);
    void reset() noexcept;
    void process(float* data, int frames) noexcept;
private:
    double phase_ = 0.0, flutter_ = 0.0, pop_ = 0.0, tone_ = 0.0;
    std::uint32_t seed_ = 1;
    detail::StereoBuffer buffer_;
    detail::Biquad low_, high_;
    std::array<detail::Ramp, 4> controls_;
    double noise() noexcept;
    void configure(int samples) noexcept;
};

struct Stutter : Base {
    struct Params { float sliceMs = 120.0f, repeats = 4.0f; } params;
    void prepare(double sampleRate, int maxBlock);
    void reset() noexcept;
    void process(float* data, int frames) noexcept;
private:
    std::vector<std::array<float, 2>> slice_;
    int at_ = 0, turn_ = 0, length_ = 0, turns_ = 1;
};

struct Exciter : Base {
    struct Params { float amount = 0.4f, frequencyHz = 3500.0f; } params;
    void prepare(double sampleRate, int maxBlock);
    void reset() noexcept;
    void process(float* data, int frames) noexcept;
private:
    detail::Ramp amount_;
    detail::Biquad split_, clear_;
    void configure(int samples) noexcept;
};

struct SubBass : Base {
    struct Params { float amount = 0.6f, frequencyHz = 90.0f; } params;
    void prepare(double sampleRate, int maxBlock);
    void reset() noexcept;
    void process(float* data, int frames) noexcept;
private:
    detail::Ramp amount_;
    std::array<detail::Biquad, 2> band_;
    detail::Biquad smooth_;
    double before_ = 0.0, sign_ = 1.0, envelope_ = 0.0;
    void configure(int samples) noexcept;
};

struct Loud : Base {
    struct Params { float gainDb = 6.0f, ceilingDb = -1.0f; } params;
    void prepare(double sampleRate, int maxBlock);
    void reset() noexcept;
    void process(float* data, int frames) noexcept;
private:
    detail::Ramp gain_;
    Limiter limiter_;
    void configure(int samples) noexcept;
};

struct AutoTune : Base {
    enum Scale { Major = 0, Minor = 1, Chromatic = 2, Pentatonic = 3 };
    struct Params { int key = 0, scale = Major; float strength = 1.0f, speed = 0.8f; } params;
    void prepare(double sampleRate, int maxBlock);
    void reset() noexcept;
    void process(float* data, int frames) noexcept;
    /** the last note heard, in MIDI numbers; 0 when there was none */
    double heard() const noexcept { return heard_; }
private:
    static constexpr int kWindow = 1024;
    PitchShifter shifter_;
    std::vector<float> voice_, line_;
    std::vector<double> gaps_;
    int step_ = 4, filled_ = 0, since_ = 0;
    double sum_ = 0.0, heard_ = 0.0, shift_ = 0.0;
    int summed_ = 0;
    void listen() noexcept;
};

struct DeEsser : Base {
    struct Params { float amount = 0.6f, frequencyHz = 5500.0f; } params;
    void prepare(double sampleRate, int maxBlock);
    void reset() noexcept;
    void process(float* data, int frames) noexcept;
private:
    detail::Ramp amount_;
    detail::Biquad sharp_;
    double high_ = 0.0, whole_ = 0.0, gain_ = 1.0, glide_ = 0.5;
    std::array<std::array<double, 2>, 2> soft_{};
    void configure(int samples) noexcept;
};

}
