#include "audio_more.h"

#include <algorithm>
#include <cmath>

namespace dsp {
namespace {

constexpr double pi = 3.14159265358979323846;

double bound(double value, double low, double high, double fallback) noexcept {
    return std::isfinite(value) ? std::clamp(value, low, high) : fallback;
}

double clean(double value) noexcept {
    return std::isfinite(value) && std::abs(value) >= 1.0e-24 ? value : 0.0;
}

float output(double value) noexcept {
    return static_cast<float>(std::clamp(clean(value), -1.0e12, 1.0e12));
}

void turn(double& phase, double step) noexcept {
    phase += step;
    if (phase >= 2.0 * pi) phase -= 2.0 * pi;
}

double pole(double milliseconds, double sampleRate) noexcept {
    return std::exp(-1.0 / (milliseconds * 0.001 * sampleRate));
}

}

void Base::start(double sampleRate) noexcept {
    sampleRate_ = bound(sampleRate, 8000.0, 192000.0, 48000.0);
    rampSamples_ = static_cast<int>(std::round(sampleRate_ * 0.015));
    prepared_ = true;
}

void Chorus::prepare(double sampleRate, int) {
    start(sampleRate);
    buffer_.prepare(static_cast<std::size_t>(std::ceil(sampleRate_ * 0.05)) + 4);
    reset();
}

void Chorus::configure(int samples) noexcept {
    controls_[0].set(2.0 * pi * bound(params.rateHz, 0.05, 8.0, 0.8) / sampleRate_, samples);
    controls_[1].set(bound(params.depth, 0.0, 1.0, 0.5), samples);
    controls_[2].set(bound(params.width, 0.0, 1.0, 1.0), samples);
}

void Chorus::reset() noexcept {
    buffer_.clear();
    for (std::size_t voice = 0; voice < 3; ++voice) phases_[voice] = static_cast<double>(voice) * 2.0 * pi / 3.0;
    configure(0);
}

void Chorus::process(float* data, int frames) noexcept {
    if (!prepared_ || !data || frames <= 0) return;
    configure(rampSamples_);
    const double middle = 0.018 * sampleRate_, swing = 0.007 * sampleRate_;
    for (int frame = 0; frame < frames; ++frame) {
        for (auto& control : controls_) control.next();
        const double depth = controls_[1].value, apart = controls_[2].value;
        const double left = clean(data[2 * frame]), right = clean(data[2 * frame + 1]);
        buffer_.write(left, right);
        double wet[2] = {0.0, 0.0};
        for (int voice = 0; voice < 3; ++voice) {
            double& at = phases_[static_cast<std::size_t>(voice)];
            const double delay = middle + swing * depth * std::sin(at);
            turn(at, controls_[0].value * (1.0 + 0.13 * voice));
            const double pan = 0.5 + 0.5 * apart * (voice - 1);
            const double sound = 0.5 * (buffer_.read(delay, 0) + buffer_.read(delay, 1));
            const double l = buffer_.read(delay, 0) * 0.6 + sound * 0.4, r = buffer_.read(delay, 1) * 0.6 + sound * 0.4;
            wet[0] += l * std::sqrt(1.0 - pan);
            wet[1] += r * std::sqrt(pan);
        }
        buffer_.advance();
        data[2 * frame] = output(0.72 * left + 0.5 * depth * wet[0] + 0.28 * (1.0 - depth) * left);
        data[2 * frame + 1] = output(0.72 * right + 0.5 * depth * wet[1] + 0.28 * (1.0 - depth) * right);
    }
}

void Flanger::prepare(double sampleRate, int) {
    start(sampleRate);
    buffer_.prepare(static_cast<std::size_t>(std::ceil(sampleRate_ * 0.012)) + 4);
    reset();
}

void Flanger::configure(int samples) noexcept {
    controls_[0].set(2.0 * pi * bound(params.rateHz, 0.02, 8.0, 0.3) / sampleRate_, samples);
    controls_[1].set(bound(params.depth, 0.0, 1.0, 0.6), samples);
    controls_[2].set(bound(params.feedback, 0.0, 0.92, 0.5), samples);
}

void Flanger::reset() noexcept {
    buffer_.clear();
    phase_ = 0.0;
    configure(0);
}

void Flanger::process(float* data, int frames) noexcept {
    if (!prepared_ || !data || frames <= 0) return;
    configure(rampSamples_);
    for (int frame = 0; frame < frames; ++frame) {
        for (auto& control : controls_) control.next();
        const double left = clean(data[2 * frame]), right = clean(data[2 * frame + 1]), depth = controls_[1].value;
        const double reach = 0.0045 * sampleRate_ * depth, least = 0.0006 * sampleRate_ + 1.0;
        const double a = buffer_.read(least + reach * (0.5 - 0.5 * std::cos(phase_)), 0);
        const double b = buffer_.read(least + reach * (0.5 - 0.5 * std::cos(phase_ + 0.5 * pi)), 1);
        const double back = controls_[2].value;
        buffer_.write(left + back * a, right + back * b);
        buffer_.advance();
        turn(phase_, controls_[0].value);
        const double keep = 1.0 / (1.0 + 0.45 * depth);
        data[2 * frame] = output(keep * (left + depth * a));
        data[2 * frame + 1] = output(keep * (right + depth * b));
    }
}

void Phaser::prepare(double sampleRate, int) {
    start(sampleRate);
    reset();
}

void Phaser::configure(int samples) noexcept {
    controls_[0].set(2.0 * pi * bound(params.rateHz, 0.02, 8.0, 0.4) / sampleRate_, samples);
    controls_[1].set(bound(params.depth, 0.0, 1.0, 0.7), samples);
    controls_[2].set(bound(params.feedback, 0.0, 0.9, 0.4), samples);
}

void Phaser::reset() noexcept {
    in_ = {};
    out_ = {};
    last_ = {};
    phase_ = 0.0;
    configure(0);
}

void Phaser::process(float* data, int frames) noexcept {
    if (!prepared_ || !data || frames <= 0) return;
    configure(rampSamples_);
    for (int frame = 0; frame < frames; ++frame) {
        for (auto& control : controls_) control.next();
        for (std::size_t channel = 0; channel < 2; ++channel) {
            const double sweep = 0.5 - 0.5 * std::cos(phase_ + static_cast<double>(channel) * 0.35 * pi);
            const double hertz = std::min(300.0 * std::pow(14.0, sweep * controls_[1].value), sampleRate_ * 0.45);
            const double w = std::tan(pi * hertz / sampleRate_), c = (w - 1.0) / (w + 1.0);
            const double dry = clean(data[2 * frame + static_cast<int>(channel)]);
            double x = dry + controls_[2].value * last_[channel];
            for (std::size_t stage = 0; stage < 6; ++stage) {
                const double y = c * x + in_[channel][stage] - c * out_[channel][stage];
                in_[channel][stage] = x;
                out_[channel][stage] = clean(y);
                x = y;
            }
            last_[channel] = clean(x);
            data[2 * frame + static_cast<int>(channel)] = output(0.5 * (dry + x) + 0.5 * dry * (1.0 - controls_[1].value) * 0.5);
        }
        turn(phase_, controls_[0].value);
    }
}

void Tremolo::prepare(double sampleRate, int) {
    start(sampleRate);
    reset();
}

void Tremolo::configure(int samples) noexcept {
    controls_[0].set(2.0 * pi * bound(params.rateHz, 0.1, 40.0, 5.0) / sampleRate_, samples);
    controls_[1].set(bound(params.depth, 0.0, 1.0, 0.6), samples);
}

void Tremolo::reset() noexcept {
    phase_ = 0.0;
    level_ = {{1.0, 1.0}};
    configure(0);
}

void Tremolo::process(float* data, int frames) noexcept {
    if (!prepared_ || !data || frames <= 0) return;
    configure(rampSamples_);
    // a chopped gate still needs a couple of milliseconds to open, or it clicks
    const double soften = params.chopped ? pole(1.5, sampleRate_) : 0.0;
    for (int frame = 0; frame < frames; ++frame) {
        for (auto& control : controls_) control.next();
        for (std::size_t channel = 0; channel < 2; ++channel) {
            const double at = phase_ + (params.sides && channel == 1 ? pi : 0.0);
            double wave = 0.5 + 0.5 * std::cos(at);
            if (params.chopped) wave = std::cos(at) >= 0.0 ? 1.0 : 0.0;
            level_[channel] = wave + (level_[channel] - wave) * soften;
            const int i = 2 * frame + static_cast<int>(channel);
            data[i] = output(clean(data[i]) * (1.0 - controls_[1].value * (1.0 - level_[channel])));
        }
        turn(phase_, controls_[0].value);
    }
}

void Crusher::prepare(double sampleRate, int) {
    start(sampleRate);
    reset();
}

void Crusher::configure(int samples) noexcept {
    controls_[0].set(std::exp2(bound(params.bits, 1.0, 16.0, 8.0) - 1.0), samples);
    controls_[1].set(std::min(1.0, bound(params.rateHz, 200.0, 48000.0, 11025.0) / sampleRate_), samples);
}

void Crusher::reset() noexcept {
    phase_ = 1.0;
    held_ = {};
    configure(0);
}

void Crusher::process(float* data, int frames) noexcept {
    if (!prepared_ || !data || frames <= 0) return;
    configure(rampSamples_);
    for (int frame = 0; frame < frames; ++frame) {
        for (auto& control : controls_) control.next();
        phase_ += controls_[1].value;
        if (phase_ >= 1.0) {
            phase_ -= std::floor(phase_);
            const double steps = controls_[0].value;
            for (std::size_t channel = 0; channel < 2; ++channel)
                held_[channel] = std::round(std::clamp(clean(data[2 * frame + static_cast<int>(channel)]), -4.0, 4.0) * steps) / steps;
        }
        data[2 * frame] = output(held_[0]);
        data[2 * frame + 1] = output(held_[1]);
    }
}

void Width::prepare(double sampleRate, int) {
    start(sampleRate);
    reset();
}

void Width::configure(int samples) noexcept { width_.set(bound(params.width, 0.0, 3.0, 1.5), samples); }

void Width::reset() noexcept { configure(0); }

void Width::process(float* data, int frames) noexcept {
    if (!prepared_ || !data || frames <= 0) return;
    configure(rampSamples_);
    for (int frame = 0; frame < frames; ++frame) {
        const double width = width_.next(), left = clean(data[2 * frame]), right = clean(data[2 * frame + 1]);
        const double middle = 0.5 * (left + right), side = 0.5 * (left - right) * width, keep = width > 1.0 ? 2.0 / (1.0 + width) : 1.0;
        const double level = 0.5 + 0.5 * keep;
        data[2 * frame] = output((middle + side) * level);
        data[2 * frame + 1] = output((middle - side) * level);
    }
}

void VocalCut::prepare(double sampleRate, int) {
    start(sampleRate);
    reset();
}

void VocalCut::configure(int samples) noexcept {
    amount_.set(bound(params.amount, 0.0, 1.0, 1.0), samples);
    for (auto& band : low_) band.set(detail::Shape::LowPass, sampleRate_, bound(params.bassHz, 40.0, 400.0, 160.0), 0.0, 0.70710678, samples);
}

void VocalCut::reset() noexcept {
    for (auto& band : low_) band.clear();
    configure(0);
}

void VocalCut::process(float* data, int frames) noexcept {
    if (!prepared_ || !data || frames <= 0) return;
    configure(rampSamples_);
    for (int frame = 0; frame < frames; ++frame) {
        for (auto& band : low_) band.tick();
        const double amount = amount_.next(), left = clean(data[2 * frame]), right = clean(data[2 * frame + 1]);
        // a voice sits in the middle; what the two sides share goes, and the bass, which is shared too, comes back
        const double middle = 0.5 * (left + right), bass = low_[1].run(low_[0].run(middle, 0), 0), gone = amount * (middle - bass);
        const double lift = 1.0 + 0.35 * amount;
        data[2 * frame] = output((left - gone - bass) * lift + bass);
        data[2 * frame + 1] = output((right - gone - bass) * lift + bass);
    }
}

void Wah::prepare(double sampleRate, int) {
    start(sampleRate);
    reset();
}

void Wah::configure(int samples) noexcept {
    controls_[0].set(2.0 * pi * bound(params.rateHz, 0.05, 12.0, 1.5) / sampleRate_, samples);
    controls_[1].set(bound(params.depth, 0.0, 1.0, 0.7), samples);
    controls_[2].set(bound(params.resonance, 0.7, 12.0, 4.0), samples);
}

void Wah::reset() noexcept {
    phase_ = 0.0;
    state_ = {};
    configure(0);
}

void Wah::process(float* data, int frames) noexcept {
    if (!prepared_ || !data || frames <= 0) return;
    configure(rampSamples_);
    for (int frame = 0; frame < frames; ++frame) {
        for (auto& control : controls_) control.next();
        const double depth = controls_[1].value, hertz = 380.0 * std::pow(7.0, 0.5 + depth * (0.5 - 0.5 * std::cos(phase_) - 0.5));
        const double g = std::tan(pi * std::min(hertz, sampleRate_ * 0.45) / sampleRate_), k = 1.0 / controls_[2].value, a = 1.0 / (1.0 + g * (g + k));
        for (std::size_t channel = 0; channel < 2; ++channel) {
            auto& s = state_[channel];
            const int i = 2 * frame + static_cast<int>(channel);
            const double dry = clean(data[i]), v3 = dry - s[1], v1 = a * s[0] + a * g * v3, v2 = s[1] + g * v1;
            s[0] = clean(2.0 * v1 - s[0]);
            s[1] = clean(2.0 * v2 - s[1]);
            data[i] = output(0.35 * dry + 0.9 * v1 + 0.3 * v2);
        }
        turn(phase_, controls_[0].value);
    }
}

void Vinyl::prepare(double sampleRate, int) {
    start(sampleRate);
    buffer_.prepare(static_cast<std::size_t>(std::ceil(sampleRate_ * 0.03)) + 4);
    reset();
}

double Vinyl::noise() noexcept {
    seed_ ^= seed_ << 13;
    seed_ ^= seed_ >> 17;
    seed_ ^= seed_ << 5;
    return static_cast<double>(seed_) / 2147483648.0 - 1.0;
}

void Vinyl::configure(int samples) noexcept {
    controls_[0].set(bound(params.wow, 0.0, 1.0, 0.3), samples);
    controls_[1].set(bound(params.crackle, 0.0, 1.0, 0.4), samples);
    controls_[2].set(bound(params.hiss, 0.0, 1.0, 0.2), samples);
    const double age = bound(params.age, 0.0, 1.0, 0.5);
    low_.set(detail::Shape::LowPass, sampleRate_, 16000.0 * std::pow(0.18, age), 0.0, 0.70710678, samples);
    high_.set(detail::Shape::HighPass, sampleRate_, 20.0 * std::pow(12.0, age), 0.0, 0.70710678, samples);
}

void Vinyl::reset() noexcept {
    buffer_.clear();
    low_.clear();
    high_.clear();
    phase_ = flutter_ = pop_ = tone_ = 0.0;
    seed_ = 0x2545F491u;
    configure(0);
}

void Vinyl::process(float* data, int frames) noexcept {
    if (!prepared_ || !data || frames <= 0) return;
    configure(rampSamples_);
    const double decay = pole(0.35, sampleRate_);
    for (int frame = 0; frame < frames; ++frame) {
        for (auto& control : controls_) control.next();
        low_.tick();
        high_.tick();
        const double wow = controls_[0].value;
        const double delay = 2.0 + sampleRate_ * wow * (0.0045 * (1.0 - std::cos(phase_)) + 0.00018 * (1.0 - std::cos(flutter_)));
        buffer_.write(data[2 * frame], data[2 * frame + 1]);
        const double sound[2] = {buffer_.read(delay, 0), buffer_.read(delay, 1)};
        buffer_.advance();
        turn(phase_, 2.0 * pi * 0.55 / sampleRate_);
        turn(flutter_, 2.0 * pi * 6.3 / sampleRate_);
        const double crackle = controls_[1].value;
        if (crackle > 0.0 && 0.5 + 0.5 * noise() < crackle * crackle * 42.0 / sampleRate_) pop_ = noise() * (0.15 + 0.6 * std::abs(noise()));
        pop_ = clean(pop_ * decay);
        const double speck = crackle * 0.5 * pop_ * (0.6 + 0.4 * noise());
        tone_ += 0.35 * (noise() - tone_);
        const double floor = controls_[2].value * 0.018 * tone_ + speck;
        for (int channel = 0; channel < 2; ++channel)
            data[2 * frame + channel] = output(high_.run(low_.run(sound[channel], channel), channel) + floor);
    }
}

void Stutter::prepare(double sampleRate, int) {
    start(sampleRate);
    slice_.assign(static_cast<std::size_t>(std::ceil(sampleRate_ * 1.0)) + 1, {});
    reset();
}

void Stutter::reset() noexcept {
    at_ = turn_ = length_ = 0;
    turns_ = 1;
}

void Stutter::process(float* data, int frames) noexcept {
    if (!prepared_ || !data || frames <= 0) return;
    for (int frame = 0; frame < frames; ++frame) {
        if (at_ >= length_) {
            at_ = 0;
            if (length_ == 0 || ++turn_ >= turns_) {
                turn_ = 0;
                length_ = std::clamp(static_cast<int>(bound(params.sliceMs, 10.0, 1000.0, 120.0) * 0.001 * sampleRate_), 64, static_cast<int>(slice_.size()));
                turns_ = static_cast<int>(std::lround(bound(params.repeats, 1.0, 16.0, 4.0)));
            }
        }
        auto& kept = slice_[static_cast<std::size_t>(at_)];
        if (turn_ == 0) kept = {{data[2 * frame], data[2 * frame + 1]}};
        if (turns_ > 1) {
            const int edge = std::min(length_ / 4, static_cast<int>(sampleRate_ * 0.003));
            const double open = edge > 0 ? std::clamp(static_cast<double>(std::min(at_, length_ - 1 - at_)) / edge, 0.0, 1.0) : 1.0;
            data[2 * frame] = output(kept[0] * open);
            data[2 * frame + 1] = output(kept[1] * open);
        }
        ++at_;
    }
}

void Exciter::prepare(double sampleRate, int) {
    start(sampleRate);
    reset();
}

void Exciter::configure(int samples) noexcept {
    const double hertz = bound(params.frequencyHz, 1000.0, 9000.0, 3500.0);
    amount_.set(bound(params.amount, 0.0, 1.0, 0.4), samples);
    split_.set(detail::Shape::HighPass, sampleRate_, hertz, 0.0, 0.70710678, samples);
    clear_.set(detail::Shape::HighPass, sampleRate_, hertz, 0.0, 0.70710678, samples);
}

void Exciter::reset() noexcept {
    split_.clear();
    clear_.clear();
    configure(0);
}

void Exciter::process(float* data, int frames) noexcept {
    if (!prepared_ || !data || frames <= 0) return;
    configure(rampSamples_);
    for (int frame = 0; frame < frames; ++frame) {
        split_.tick();
        clear_.tick();
        const double amount = amount_.next();
        for (int channel = 0; channel < 2; ++channel) {
            const double dry = clean(data[2 * frame + channel]), high = split_.run(dry, channel);
            const double rich = std::tanh(4.0 * high) + 0.25 * std::tanh(6.0 * std::abs(high));
            data[2 * frame + channel] = output(dry + amount * 0.45 * clear_.run(rich, channel));
        }
    }
}

void SubBass::prepare(double sampleRate, int) {
    start(sampleRate);
    reset();
}

void SubBass::configure(int samples) noexcept {
    const double hertz = bound(params.frequencyHz, 40.0, 200.0, 90.0);
    amount_.set(bound(params.amount, 0.0, 1.0, 0.6), samples);
    for (auto& band : band_) band.set(detail::Shape::LowPass, sampleRate_, hertz, 0.0, 0.70710678, samples);
    smooth_.set(detail::Shape::LowPass, sampleRate_, hertz * 0.75, 0.0, 0.70710678, samples);
}

void SubBass::reset() noexcept {
    for (auto& band : band_) band.clear();
    smooth_.clear();
    before_ = envelope_ = 0.0;
    sign_ = 1.0;
    configure(0);
}

void SubBass::process(float* data, int frames) noexcept {
    if (!prepared_ || !data || frames <= 0) return;
    configure(rampSamples_);
    const double fall = pole(60.0, sampleRate_);
    for (int frame = 0; frame < frames; ++frame) {
        for (auto& band : band_) band.tick();
        smooth_.tick();
        const double left = clean(data[2 * frame]), right = clean(data[2 * frame + 1]);
        const double low = band_[1].run(band_[0].run(0.5 * (left + right), 0), 0);
        // one flip for each whole wave: a note an octave down that follows the loudness of the bass
        if (before_ <= 0.0 && low > 0.0) sign_ = -sign_;
        before_ = low;
        envelope_ = std::max(std::abs(low), envelope_ * fall);
        const double sub = smooth_.run(sign_ * envelope_, 0) * 1.5 * amount_.next();
        data[2 * frame] = output(left + sub);
        data[2 * frame + 1] = output(right + sub);
    }
}

void Loud::prepare(double sampleRate, int maxBlock) {
    start(sampleRate);
    limiter_.prepare(sampleRate_, maxBlock);
    reset();
}

void Loud::configure(int samples) noexcept {
    gain_.set(std::pow(10.0, 0.05 * bound(params.gainDb, 0.0, 30.0, 6.0)), samples);
    limiter_.params.ceilingDb = static_cast<float>(bound(params.ceilingDb, -12.0, 0.0, -1.0));
}

void Loud::reset() noexcept {
    configure(0);
    limiter_.reset();
}

void Loud::process(float* data, int frames) noexcept {
    if (!prepared_ || !data || frames <= 0) return;
    configure(rampSamples_);
    for (int frame = 0; frame < frames; ++frame) {
        const double gain = gain_.next();
        data[2 * frame] = output(clean(data[2 * frame]) * gain);
        data[2 * frame + 1] = output(clean(data[2 * frame + 1]) * gain);
    }
    limiter_.process(data, frames);
}

void AutoTune::prepare(double sampleRate, int maxBlock) {
    start(sampleRate);
    shifter_.prepare(sampleRate_, maxBlock);
    step_ = std::max(1, static_cast<int>(std::lround(sampleRate_ / 12000.0)));
    voice_.assign(kWindow, 0.0f);
    line_.assign(kWindow, 0.0f);
    gaps_.assign(kWindow / 2, 0.0);
    reset();
}

void AutoTune::reset() noexcept {
    std::fill(voice_.begin(), voice_.end(), 0.0f);
    filled_ = since_ = summed_ = 0;
    sum_ = heard_ = shift_ = 0.0;
    shifter_.params.semitones = 0.0f;
    shifter_.reset();
}

void AutoTune::listen() noexcept {
    const double rate = sampleRate_ / step_;
    for (int i = 0; i < kWindow; ++i) line_[static_cast<std::size_t>(i)] = voice_[static_cast<std::size_t>((filled_ + i) % kWindow)];
    const int longest = std::min(kWindow / 2 - 1, static_cast<int>(rate / 70.0)), shortest = std::max(2, static_cast<int>(rate / 900.0)), span = kWindow / 2;
    double power = 0.0;
    for (int i = 0; i < span; ++i) power += line_[static_cast<std::size_t>(i + span / 2)] * line_[static_cast<std::size_t>(i + span / 2)];
    heard_ = 0.0;
    if (power / span < 1.0e-5) return;
    double sum = 0.0;
    int best = -1;
    for (int lag = 1; lag <= longest; ++lag) {
        double gap = 0.0;
        for (int i = 0; i < span; ++i) {
            const double d = line_[static_cast<std::size_t>(i)] - line_[static_cast<std::size_t>(i + lag)];
            gap += d * d;
        }
        sum += gap;
        gaps_[static_cast<std::size_t>(lag)] = sum > 0.0 ? gap * lag / sum : 1.0;
    }
    for (int lag = shortest; lag < longest; ++lag) {
        const double here = gaps_[static_cast<std::size_t>(lag)];
        if (here < 0.15 && here <= gaps_[static_cast<std::size_t>(lag + 1)] && here <= gaps_[static_cast<std::size_t>(lag - 1)]) { best = lag; break; }
    }
    if (best < 0) return;
    const double a = gaps_[static_cast<std::size_t>(best - 1)], b = gaps_[static_cast<std::size_t>(best)], c = gaps_[static_cast<std::size_t>(best + 1)];
    const double bend = a - 2.0 * b + c, lag = best + (std::abs(bend) > 1.0e-12 ? 0.5 * (a - c) / bend : 0.0);
    heard_ = 69.0 + 12.0 * std::log2(rate / lag / 440.0);
}

void AutoTune::process(float* data, int frames) noexcept {
    if (!prepared_ || !data || frames <= 0) return;
    static constexpr std::array<std::array<bool, 12>, 4> scales{{
        {{true, false, true, false, true, true, false, true, false, true, false, true}},
        {{true, false, true, true, false, true, false, true, true, false, true, false}},
        {{true, true, true, true, true, true, true, true, true, true, true, true}},
        {{true, false, true, false, true, false, false, true, false, true, false, false}},
    }};
    for (int frame = 0; frame < frames; ++frame) {
        sum_ += 0.5 * (clean(data[2 * frame]) + clean(data[2 * frame + 1]));
        if (++summed_ < step_) continue;
        voice_[static_cast<std::size_t>(filled_)] = static_cast<float>(sum_ / step_);
        filled_ = (filled_ + 1) % kWindow;
        sum_ = 0.0;
        summed_ = 0;
        ++since_;
    }
    if (since_ >= 128) {
        since_ = 0;
        listen();
        double wanted = 0.0;
        if (heard_ > 0.0) {
            const auto& scale = scales[static_cast<std::size_t>(std::clamp(params.scale, 0, 3))];
            double nearest = 99.0;
            for (int note = static_cast<int>(std::floor(heard_)) - 3; note <= static_cast<int>(std::ceil(heard_)) + 3; ++note) {
                if (!scale[static_cast<std::size_t>(((note - params.key) % 12 + 12) % 12)]) continue;
                if (std::abs(note - heard_) < std::abs(nearest)) nearest = note - heard_;
            }
            wanted = nearest * bound(params.strength, 0.0, 1.0, 1.0);
        }
        const double quick = std::pow(bound(params.speed, 0.0, 1.0, 0.8), 2.0);
        shift_ += (wanted - shift_) * (0.04 + 0.96 * quick);
        shifter_.params.semitones = static_cast<float>(shift_);
    }
    shifter_.process(data, frames);
}

void DeEsser::prepare(double sampleRate, int) {
    start(sampleRate);
    reset();
}

void DeEsser::configure(int samples) noexcept {
    amount_.set(bound(params.amount, 0.0, 1.0, 0.6), samples);
    const double hertz = bound(params.frequencyHz, 2500.0, 10000.0, 5500.0);
    sharp_.set(detail::Shape::HighPass, sampleRate_, hertz, 0.0, 0.70710678, samples);
    glide_ = 1.0 - std::exp(-2.0 * pi * hertz * 0.8 / sampleRate_);
}

void DeEsser::reset() noexcept {
    sharp_.clear();
    high_ = whole_ = 0.0;
    gain_ = 1.0;
    soft_ = {};
    configure(0);
}

void DeEsser::process(float* data, int frames) noexcept {
    if (!prepared_ || !data || frames <= 0) return;
    configure(rampSamples_);
    const double slow = pole(18.0, sampleRate_), quick = pole(2.0, sampleRate_);
    for (int frame = 0; frame < frames; ++frame) {
        sharp_.tick();
        const double left = clean(data[2 * frame]), right = clean(data[2 * frame + 1]);
        const double a = sharp_.run(left, 0), b = sharp_.run(right, 1);
        high_ = clean(std::max(a * a + b * b, high_ * quick));
        whole_ = clean(whole_ * slow + (1.0 - slow) * (left * left + right * right));
        const double share = high_ / (whole_ + 1.0e-9), over = std::clamp((share - 0.35) / 1.2, 0.0, 1.0);
        const double wanted = 1.0 - amount_.next() * 0.92 * over;
        gain_ = wanted + (gain_ - wanted) * (wanted < gain_ ? quick : slow);
        for (std::size_t channel = 0; channel < 2; ++channel) {
            double x = channel == 0 ? left : right;
            for (double& low : soft_[channel]) {
                low = clean(low + glide_ * (x - low));
                x = low + (x - low) * gain_;
            }
            data[2 * frame + static_cast<int>(channel)] = output(x);
        }
    }
}

}
