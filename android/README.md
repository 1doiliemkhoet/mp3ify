# MP3ify Android (experimental)
ARM64 prototype. Android 10+ required for export. Uses youtubedl-android and its FFmpeg package. Download single URLs, extract MP3 or original audio, or convert a local video. Output is published to Downloads/MP3ify. Use only media you have permission to download.
Build: Gradle 8.9, JDK 17, Android SDK 35; run gradle -p android :app:assembleDebug.
Not yet device-tested. Dependency resolution, native FFmpeg executable location, extraction and current YouTube compatibility require verification. No foreground service, playlist, cancellation, VBR or auto-update yet. Windows CLI is unchanged.
