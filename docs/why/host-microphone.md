# Host microphone on request

## Decision

Android receives the host microphone only when the owner asks for it at the start of a session: `start --microphone=yes` or `session.start` with `microphone: true`. Without the request the Android Emulator opens no recording device of the host. The request holds for one session and is never stored in the machine or its launch specification, see [microphone](../how/launch.md#microphone).

## Context

The Android Emulator records through the same QEMU driver of the host that plays the sound: Core Audio, DirectSound or PulseAudio. It sends the host input to the guest only with `-allow-host-audio` and otherwise zeroes it. A machine runs OEM firmware with applications that record audio, and a session often runs unattended in the background, so an open microphone can capture the room around the host without anyone noticing. Opening a recording device also falls under the microphone indicator and permissions of the host system.

## Alternatives

**Always open the microphone.** Every session would record the host, including automated runs that never need the input, and the microphone indicator and permissions of the host would follow every start.

**A setting of the machine.** A prepared machine runs on other hosts without rebuilding, so a stored setting would open the microphone of a host whose user did not choose it.

**A runtime switch through the emulator console.** The console command `avd hostmicon` lets the input through only after the emulator has already opened the recording device, so the host device is open for the whole session either way.

## Argument

A per-session flag keeps the default silent and lets the person who starts the session decide for the host in front of them. The flag changes only the QEMU input route and the emulator option, so the guest sees the same sound device in both cases, and an Android checkpoint saved without the microphone resumes with it.

## Consequences

A session started without the flag records silence; enabling the microphone needs a new `start` or `restart`. `deliveries.android.microphone` reports whether the input reached the guest. The microphone shares the output route: a machine started without sound or a host without a sound server has no microphone, and `start` says why.
