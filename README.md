# UnlimitNOW Space UI layout refinement

[Implementation and tests](https://github.com/RE05CC/UnlimitNOW/commit/99478f8ff93d7760bf1f6c117b6f2950e7abac7a)

| Reference layout | 2.7.0 | Refined |
| --- | ---: | ---: |
| Landscape chrome through the navigation row | 58 dp | 44 dp |
| Landscape expanded Discover grid starts at | 122 dp | 92 dp |
| Portrait expanded Discover grid starts at | 202 dp | 140 dp |

The 2.7.0 values come from its Compose dimensions. The refined values come from the rendered layouts at 900 × 412 dp and 412 × 900 dp. The measurements start at the safe content area and use default text sizing, with search and the queue dock closed. The existing cover sizes and focus gutters are retained.

The toolbar uses 40 dp visual rows, 18 dp action glyphs, a 28 dp brand mark and 13 sp tabs. Android expands the smaller visible controls to 48 dp touch targets. There are 8 dp between stacked rows. Compact controls draw an inset focus border. The expanded catalog aligns the game count with a lighter back button and a matching filter.

The account menu narrows to 228–264 dp. The account name and membership have distinct positions, and the switch and closing action use 48 dp menu rows. The new label is **Exit app**. It uses the English fallback until its translations are available.

## Compose renders

The app's Android Compose content was rendered with sample games and an account fixture through Robolectric on API 35 with native graphics.

- [Landscape catalog and focused cover](landscape-catalog.png)
- [Portrait catalog](portrait-catalog.png)
- [Account menu](landscape-account-menu.png)

## Verification

- The x86_64 debug build and Android instrumentation APK built successfully. The regular Kotlin/JVM suite recorded 1,521 passing tests. The localization check passed for 388 used keys.
- Two host-backed Compose tests passed. They verified 48 dp touch bounds in both orientations, a tap above the refresh icon's visible bounds, D-pad focus from cover to cover and from the profile button to Discover, the filter dialog and Back action, and the account menu toggle callback.
- The Android 11 software emulator did not reach an unlocked test user after its framework restarts. The device instrumentation is built. Samsung hardware, physical controller input and system inset behavior remain to be verified on the S26 Ultra.
