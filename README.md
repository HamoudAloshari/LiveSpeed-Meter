# NetPulse – Internet Speed Test

A native Android internet diagnostics app with real network measurements (not simulated values).

## Current measurement engine
- Download: real bytes downloaded from Cloudflare's public speed-test endpoint.
- Upload: real bytes uploaded using HTTP POST to Cloudflare's public speed-test endpoint.
- Latency and jitter: repeated HTTP request timing samples.
- Results depend on server route, server load, ISP, radio conditions, and device. This app reports the measured endpoint and does not claim a universal line speed.

## Build
GitHub Actions builds a debug APK and a release Android App Bundle (AAB).
The APK is for device testing. The AAB is unsigned unless repository signing secrets are configured.

### Optional release signing
Add these repository Actions secrets:
- ANDROID_KEYSTORE_BASE64
- ANDROID_KEYSTORE_PASSWORD
- ANDROID_KEY_ALIAS
- ANDROID_KEY_PASSWORD

Use a dedicated Play upload key and keep an encrypted offline backup. Never commit keystores or passwords.

## Privacy
The app performs network tests against Cloudflare's speed-test service. It does not request location, contacts, microphone, or storage permissions. Public IP / ISP lookup is not enabled in this first build.
