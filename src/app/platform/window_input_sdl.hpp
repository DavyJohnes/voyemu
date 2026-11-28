#pragma once
#include "imgui_impl_sdl3.h"
#include "imgui_internal.h"
#include <SDL3/SDL.h>
#include <algorithm>
#include <cfloat>
#include <optional>
#include <utility>

namespace voyemu::window {
// Preserve an accepted, active mouse release before a leave in the same SDL batch.
class MouseReleaseOrder {
public:
    explicit MouseReleaseOrder(SDL_WindowID window)
        : window_(window), held_(ImGui::GetActiveID() && ImGui::GetIO().MouseDown[0]) {}

    bool process(const SDL_Event &event) {
        if (!ImGui_ImplSDL3_ProcessEvent(&event)) {
            return false;
        }

        switch (event.type) {
        case SDL_EVENT_MOUSE_BUTTON_UP:
            if (held_ && event.button.windowID == window_ &&
                event.button.button == SDL_BUTTON_LEFT) {
                release_ = event.button;
                held_ = false;
            }

            break;
        case SDL_EVENT_WINDOW_MOUSE_LEAVE:
            if (event.window.windowID == window_) {
                before_leave_ = bool(release_);
                held_ = false;
            }

            break;
        case SDL_EVENT_WINDOW_FOCUS_LOST:
        case SDL_EVENT_MOUSE_BUTTON_DOWN:
            held_ = false;
            [[fallthrough]];
        case SDL_EVENT_WINDOW_MOUSE_ENTER:
            release_.reset();
            before_leave_ = false;
            break;
        default:
            break;
        }

        return true;
    }

    // Run after the platform backend has queued its mouse-off position.
    bool restore_position(int width, int height) const {
        if (!before_leave_ || !release_ ||
            !(release_->x >= 0 && release_->x < width && release_->y >= 0 &&
              release_->y < height)) {
            return false;
        }

        const auto &events = ImGui::GetCurrentContext()->InputEventsQueue;

        if (std::none_of(events.begin(), events.end(), [](const ImGuiInputEvent &event) {
                return event.Type == ImGuiInputEventType_MousePos &&
                       event.MousePos.PosX == -FLT_MAX && event.MousePos.PosY == -FLT_MAX;
            })) {
            return false;
        }

        auto &io = ImGui::GetIO();
        io.AddMouseSourceEvent(release_->which == SDL_TOUCH_MOUSEID ? ImGuiMouseSource_TouchScreen
                                                                    : ImGuiMouseSource_Mouse);
        io.AddMousePosEvent(release_->x, release_->y);

        return true;
    }

    // Run after NewFrame so the next frame clears hover and cannot repeat the click.
    static void clear_hover() {
        ImGui::GetIO().AddMousePosEvent(-FLT_MAX, -FLT_MAX);
    }

private:
    SDL_WindowID window_;
    bool held_, before_leave_{};
    std::optional<SDL_MouseButtonEvent> release_;
};
// Synthetic SDL clicks leave the physical cursor where it was.
class SmokeClickRelease {
public:
    void queued(Uint64 timestamp, SDL_WindowID window) {
        timestamp_ = timestamp;
        window_ = window;
    }

    void receive(const SDL_Event &event) {
        if (timestamp_ && event.type == SDL_EVENT_MOUSE_BUTTON_UP &&
            event.button.windowID == window_ && event.button.button == SDL_BUTTON_LEFT &&
            event.button.timestamp == *timestamp_) {
            timestamp_.reset();
            received_ = true;
        }
    }

    void new_frame() {
        if (!std::exchange(received_, false)) {
            ImGui::NewFrame();

            return;
        }

        // The platform backend can queue the physical cursor position after the synthetic UP.
        // Let ImGui consume the release in this frame and the later position in the next one.
        auto &io = ImGui::GetIO();
        const bool previous = io.ConfigInputTrickleEventQueue;
        io.ConfigInputTrickleEventQueue = true;
        ImGui::NewFrame();
        io.ConfigInputTrickleEventQueue = previous;
    }

private:
    std::optional<Uint64> timestamp_;
    SDL_WindowID window_{};
    bool received_{};
};
} // namespace voyemu::window
