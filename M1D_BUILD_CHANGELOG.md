# M1D Build — source update

## Visual and navigation updates
- Added the M1D Code Studio entry to the home overflow menu.
- Removed the Google Play menu item from the home overflow menu. Existing AAB/export implementation remains in the project for compatibility.
- Replaced launcher assets with the M1D navy / electric-blue mark, including adaptive and monochrome launcher layers.
- Updated the shared card and primary-button styling with translucent surfaces, soft elevations and subtle accent borders (glass-inspired styling).
- App label: `M1D Build`.
- App version: `2.9.8` (version code `92`).

## M1D Code Studio
The new screen provides a compact editor, save action, run/stop controls, output panel, and local HTML/CSS/JavaScript preview.

### Runtime support implemented
- Python: runs `.py` scripts through the bundled/downloaded Python runtime. Per-project packages can be installed from PyPI into the workspace using the existing dependency installer.
- PHP: runs `.php` scripts when the PHP runtime is installed. Composer package installation is not implemented in this screen.
- Go: runs `.go` files using the app's Go toolchain when installed. Go modules can be added using `go get`.
- Node.js: executes user scripts using the app's Node service and provides a local console preview. npm is not bundled by the current Node engine integration, so npm package installation is not offered here.
- JavaScript (Web), HTML and CSS: run/preview inside Android WebView. This is browser JavaScript, not Node.js.

Java, Kotlin, C, C++, Rust and other languages are not included as active runners in this update. Each needs its own compatible compiler/runtime and package manager on Android; they are not silently represented as supported.

## Build verification
A Kotlin compilation task was attempted, but the Gradle wrapper could not download Gradle 9.4.1 because `services.gradle.org` could not be resolved in the build environment. Therefore this archive has not been compiler-verified and no APK is included. Use a compatible Android Studio / Gradle environment with JDK 17 and Android SDK 36 to build `assembleStandardDebug` after resolving dependencies.
