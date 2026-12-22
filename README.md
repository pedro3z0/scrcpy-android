# Scrcpy Android Client

A native Android client for [scrcpy](https://github.com/Genymobile/scrcpy) that allows one Android device to mirror and control another Android device.

## Features

- **Video Mirroring**: H.264/H.265/AV1 decoding via MediaCodec
- **Touch Control**: Full touch event translation to remote device
- **Navigation**: Virtual back/home/recents buttons
- **Device Controls**: Volume, power, screen rotation
- **Clipboard Sync**: Bidirectional clipboard sharing
- **Low Latency**: Direct TCP connection with minimal buffering

## Requirements

- **Client Device**: Android 8.0+ (API 26)
- **Target Device**: Any Android with USB debugging enabled
- **Network**: Both devices on same network, or USB connection

## Setup

### 1. Prepare the Target Device

On the target Android device:
1. Enable Developer Options
2. Enable USB Debugging
3. Enable Wireless Debugging (for network mode)

### 2. Start the Server

From a computer with ADB access to the target device:

```bash
# Push the server to the target device
adb push scrcpy-server-v5.1 /data/local/tmp/scrcpy-server.jar

# Forward the port
adb forward tcp:27183 localabstract:scrcpy

# Start the server
adb shell CLASSPATH=/data/local/tmp/scrcpy-server.jar \
    app_process / com.genymobile.scrcpy.Server 5.1 \
    tunnel_forward=true send_dummy_byte=false
```

> The client and the server must run the exact same scrcpy version: the
> protocol has no backward or forward compatibility. The version spoken by
> the client is `Constants.SCRCPY_SERVER_VERSION`.

### 3. Connect from Client

1. Open the Scrcpy Client app on your client device
2. Enter the IP address of your computer (or localhost if USB)
3. Tap Connect

## Cloning & Submodule Initialization

To clone this repository along with its native `scrcpy` dependency (submodule), run:

```bash
git clone --recursive https://github.com/pedro3z0/scrcpy-android.git
```

If you have already cloned the repository without submodules, initialize them manually:

```bash
git submodule update --init --recursive
```

The `scrcpy` submodule tracks the upstream `master` branch, so you can always
update to the latest scrcpy source (and then rebuild the server) with:

```bash
git submodule update --remote scrcpy
```

## Building & Server Compilation

The project integrates a custom Gradle build pipeline that natively compiles Genymobile's `scrcpy-server` from the submodule and packages it directly into the Android application assets.

> When you update the submodule, also update `Constants.SCRCPY_SERVER_VERSION`
> if the scrcpy version changed, then rebuild the server (`-PbuildServer=true`).
> The client refuses to talk to a server with a different version.

To build the client application along with the server:

```bash
# Force compile scrcpy-server from source and build the client APK
./gradlew assembleDebug -PbuildServer=true
```

To compile a standard client build using the existing/cached assets:

```bash
./gradlew assembleDebug
```

The output client APK will be generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Architecture

```
app.p3dr0.scrcpyclient/
â”œâ”€â”€ data/model/       # Data classes (codecs, config, state)
â”œâ”€â”€ network/          # Socket management, protocol handling
â”‚   â””â”€â”€ protocol/     # Frame headers, control messages
â”œâ”€â”€ decoder/          # MediaCodec video/audio decoders
â”œâ”€â”€ control/          # Input handling (touch, keyboard)
â”œâ”€â”€ di/               # Hilt dependency injection
â””â”€â”€ ui/               # Compose UI (screens, components)
```

## Protocol

The client communicates with the scrcpy server over TCP:

- **Video Socket**: Receives encoded video frames with 12-byte headers
- **Audio Socket**: Receives encoded audio (OPUS/AAC)
- **Control Socket**: Bidirectional message exchange

See [scrcpy protocol documentation](https://github.com/Genymobile/scrcpy/blob/master/doc/develop.md) for details.

## License

GPLv3 - See LICENSE file

