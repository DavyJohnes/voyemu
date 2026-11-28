#pragma once
#include "media_view.hpp"

namespace voyemu::window {
int run_sdl(int argc, char **argv, media::MediaViewTransports transports = {});
}
