# Galaxy S26 Ultra qualification

**Status · Protocol only.** No phone, live service or physical measurement is represented by the fixtures. The comparison program is local and uses the Python standard library. ADB access is optional. Use only owned or authorized hardware, existing service access, games and network allowances. Do not purchase instrumentation, activate paid data, or give anyone account access to run this protocol.

## Moving to 3.2 on a phone

The 3.2.0 (222) ARM64 APK uses the permanent [Renaissance signing identity](renaissance-signing.md). Android cannot install it over the old 2.8 signer. Removing the old app deletes its local data and sign-in. Only the phone owner should perform this step.

1. Before removal, record the old baseline and confirm you can sign in to GeForce NOW again. Open **Settings → General → App Data → Create settings backup**. Save the file outside the app in a private folder that will survive uninstall. Check that the file exists. It covers settings and touch layouts. Keep it private, especially if you use a session proxy. Save any reports, recordings or other local files separately.
2. Download the signed **UnlimitNOW-3.2.0-222-arm64-v8a.apk** from the verified project checkpoint and check its SHA-256 against the release record. The app ID is `io.github.re05cc.unlimitnow`. A trusted computer with Android build tools can also run `python3 scripts/release_identity.py /path/to/signed.apk`. Expected signing certificate SHA-256 is `e29fe1ba15d4c8d5ac82d63d53ca5421e424d1e2e56d0c50ad0ccf7c8a5cf5e3`. Stop on a mismatch. The signing backup and its password are for the release owner only and are never needed on the phone.
3. When ready, uninstall only the older, differently signed UnlimitNOW. Tap the verified APK in **My Files → Downloads**. Use the Android package installer. If you enable installation from this source, turn it off again afterwards. Keep device security checks enabled. Open UnlimitNOW and sign in with your usual provider.
4. To import supported settings, use **Settings → General → App Data → Restore settings backup**. This replaces current settings. Check the account, language, favorites, per-game preferences, gamepad bindings, status readings and touch layouts. Relaunch the app and reboot once. Future updates signed with this new identity and a higher version code can install in place. Do not uninstall for those updates.

## First checks on the Galaxy S26 Ultra

- Open Home, Library, Space, search and a saved report in both orientations. Check the cutout, large text and gesture navigation. Try a non-English locale. Check for inaccessible controls, clipped labels and direction errors.
- Start a familiar game with the default transport, then try opt-in NVST in a separate session. Begin at 1080p60 in SDR. Move to 120 FPS only when supported. Verify the negotiated codec, resolution and frame rate in diagnostics. Compare frame intervals and time to first frame.
- Reconnect the controller while holding a button. Rotate and open the Quick Menu. Test a short network interruption and recovery. Check that old commands do not replay or remain pressed.
- Test microphone mute, revoke permission, change audio route and reconnect with mute on. Confirm with a consenting listener. Check local recording separately. Confirm audio and video remain in sync and capture stops when requested.
- Lock the screen, unlock, return from the background and end the session. Check that the microphone indicator, foreground notification and wake lock clear. Record battery, temperature, memory and visible stalls during a longer session.

Stop on a privacy issue, crash, stuck input or thermal warning. Use the matched protocol below for performance claims. Do not send credentials, personal session logs or local settings files.

## Matched trial design

Keep one manifest per combination of operating system build, device, display mode and brightness, client versions, plan, game scene, service region, streaming settings, network, input, audio route and scenario. Keep a separate local log of build IDs, candidate commit, camera calibration and reference versions. Use opaque labels in the manifest. No email, game title, SSID, IP, device serial or raw service identifiers are needed.

- Compare **official GeForce NOW Android**, **OpenNOW Android**, **UnlimitNOW 2.8.0** and the current candidate. Use the same legal game access and provider each time. Avoid a running session or queue left by a previous run.
- Choose a common fixed mode actually supported by all four. Try SDR H.265 at 1920×1080, 60 FPS and the same Mbps ceiling first. Repeat at 120 FPS only for clients that genuinely support it. Test AV1 and H.264 separately. Hold refresh mode, VPN, audio path, HDR policy, quality scaling, in-game FPS cap and game graphics constant. A 120 Hz display alone proves nothing about the negotiated rate.
- Match a deterministic moving scene or repeatable camera path. Use the same stationary phone position, access point, frequency band, local traffic, server region, Bluetooth state, controller firmware and USB-C adapter. Disable optional capture and overlays in timed trials. Test the overhead of enabled metrics separately. Avoid charging for battery trials. Keep ambient temperature within 1 °C, starting battery within 5 points and starting battery temperature within 1 °C. Allow a cool-down between sessions.
- A block has one slot for each client. List runs in observed order. Use at least five independent blocks when possible. If switching signing identities disrupts pairing, keep the before-removal 2.8 runs as a separate historical baseline and mark unavailable slots unmeasured. Rotate the order across blocks. On the same phone, collect all 2.8 trials before upgrading and pair predetermined blocks by comparable time of day. Document the resulting order bias and treat this as a staged comparison. Never undo the upgrade. A spare authorized phone is a different device and needs its own series.
- Mark `matched` true only when the shared controls have been verified for that run, including actual video size, codec, FPS target and server region. Keep uncertain matches false. The tool can catch some mismatches in app exports, but it cannot verify the lab conditions or the source of a measurement. If a client hides negotiated settings, report its observations as unmatched. Record failures and partial trials too. A missing value stays null or an empty series.

## Observation protocol

Use separate cold-launch, steady, interruption, handoff and extended sessions. Run with comparable starting cache states, without deleting user data. Warm up for the same interval before the motion segment. Time the streaming duration from first video to stop. Use the same duration for every client in the block. Include a motion segment of the same length for every camera trace.

| Measurement | Collection method |
| --- | --- |
| Cold startup | End the prior session and close the app normally. Verify a cold process. Measure launch tap to an interactive catalog. Separate retries, authentication and cache conditions. |
| Session startup | Measure Play to the first **controllable** picture. Log any queue separately. App startup-to-video has a different endpoint. |
| Input to visible response | Use a calibrated high-speed camera already available at ≥2× stream FPS, preferably 240 FPS or higher. In the same frame show the physical touch or controller actuation and a predictable local screen change. Subtract the first contact frame index from the first changed picture index per trial. Collect ≥100 trials per input path for p99. Report the capture period, scan direction, shutter and ±1 frame uncertainty or greater. |
| Visible cadence | Record consecutive distinct picture-change frame indices during a continuous high-motion sequence, relative to clip start. Exclude static/menu time using the predefined segment. Duplicated pictures and missed camera frames need manual inspection. Do not count a moving overlay. Visible change rate cannot attribute frame drops to a decoder or the network. |
| Memory and battery | Sample the same process at matched endpoints. PSS is proportional set size, not allocated heap. Compare a steady run ≥30 min unplugged, then a 2 h soak. Sample intermediate points in dedicated diagnostic runs. Battery temperature is distinct from CPU, GPU or skin temperature. Record Android thermal severity if actually reported. |
| Stability | Count unexpected disconnects, audio loss, stuck buttons, black video, ANRs, app exits and recoveries. Record the elapsed time and state before failure. A failed trial remains visible even if repeated. |
| Loss and handoff | On a controlled test network, compare normal Wi-Fi, repeatable contention and an intentional five-second interruption in separate files. Use only already-authorized mobile data for handoff. Measure restored, validated link to controllable picture. A trial that never recovers is failed with null recovery time. |
| Audio | Repeat a visible and audible event with speakers, wired audio and any existing Bluetooth route separately. Check drift at start and after the soak, reconnect and change routes. Measure A/V offset only with a known source and calibrated capture. |

Use at least one long run with default settings and one with a custom per-game preset. Probe touch, USB-C and Bluetooth separately. Disconnect during a held trigger, swap controllers, open the menu, return from background, wake and reconnect. Check neutral sticks, diagonals, trigger range, simultaneous presses, independent player slots, focus return and unsupported extra buttons. Inspect rotation, large type, TalkBack, dark scenes, display cutouts, zoom and stretch. With 16∶9 video, check automatic and manual status bar edges, that the video remains unobscured when space exists, and that touch passes through passive readings.

## Recording and comparing

From `android/` with the reusable environment loaded, or from the extracted offline kit

```sh
python3 scripts/compare_sessions.py --template > trial.json
python3 scripts/device_reading.py --serial "$PHONE" --package "$PACKAGE"
python3 scripts/compare_sessions.py --input trial.json > comparison.md
```

Use a new output path for each trial group. The optional endpoint helper asks the specified local ADB device only for emulator flags, battery service status and app memory. It does not change device state or upload data. Use a trusted connection. Disconnect wired debugging before untethered battery measurements. A USB cable can power the phone and distort those results. Do not simulate unplugging. If ADB is unavailable, keep the endpoints null.

1. Set `evidence` to `physical` for real readings or `synthetic` for fixtures. Set the exact `versions` of measured clients. Fill the eight condition labels with alphanumerics, underscores, dots or hyphens. Set `scenario` to `steady`, `interruption`, `handoff` or `extended`. Fill numeric `fps`, `ceiling_mbps`, `duration_s`, measured `camera_fps` if using a camera, `size` such as `1920x1080` and codec `H264`, `H265` or `AV1`.
2. Copy the complete four-slot block once per repetition. Use `completed`, `partial`, `failed` or leave a blank slot `unmeasured`. Enter actual seconds and numeric external observations only. `input_delay_frames` contains nonnegative frame **differences**, `visible_change_frames` contains strictly increasing **indices**. `interruptions` excludes the scripted outage. Paste the endpoint JSON objects under `start` and `end`. If charging occurred mid-run, exclude the battery readings.
3. In UnlimitNOW, enable local performance history before starting the run. Open a saved session or two compared sessions and select **Save measurements**. Choose a trusted local destination. Put the resulting JSON next to the manifest, set `export` to the simple filename and `slot` to 0 for the first session or 1 for the second. This is optional. Do not substitute a debug log. Older 2.8 and other clients need no exporter.
4. Inspect status, eligibility and per-run observations before reading paired differences. Runs outside ±5% duration, mismatches and non-completions are excluded from pairs. Document the exclusions and the failure rate alongside any comparison. Look for reversals across blocks and uncertainty due to camera precision, thermal order and server variance. The report does not determine a winner.

RTT summaries use sampled network observations. WebRTC can repeat a reading. NVST reports first attachment and subsequent probes separately. Compare NVST and WebRTC with separate manifests and the same delivery settings. Investigate NVST loss, receive assembly time, peak local input queue, submission time, output pacing and actual bitrate before tuning. Confirm Android selected the intended hardware decoder, actual codec, 8-bit output and refresh mode using local diagnostics. Never infer working 10-bit or HDR from an advertised capability.

Surface ranks use nearest-rank intervals rounded upward to 0.1 ms. Values above 250 ms have an overflow count and only the longest has an exact duration. A gap above 1.5 target periods is a pacing signal, not proof of a dropped frame. Active decode excludes measured outages and recoveries. Received bitrate uses valid byte-counter windows including measured zeroes. CPU is a sample average with 100% per logical core. Diagnostic ranges and app exports have different endpoints from camera results.

## Release decision

Stop qualification for data loss, auth exposure, a wrong signer, a reproducible crash, persistent input after disconnect, an unrecoverable stall, visibly broken layouts, or thermal warnings. Investigate material regressions in paired tail latency, cadence, startup, energy, recovery or memory before release. Preserve negative findings and missing cells. Synthetic tests, host renders and isolated emulator checks never qualify a production build.
