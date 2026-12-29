# Wallpapers

Press **Menu (☰)** while the Simply TV screensaver is showing to edit it. You can also open **Settings → Home screen → Wallpapers**. The **Screensaver** tile in quick settings starts it straight away.

The photo and clock fade in together. Press **Back** to fade back to where you were. If you press Back during the transition, the fade reverses immediately. Automatic photo changes take two seconds. Left and Right use a shorter fade so you can skip quickly. **Reduce motion** makes these changes instant.

- **Preview** shows the photo with the clock and credit. Use Left or Right to browse while the screensaver is running. Back returns to the previous screen. A locked profile requires unlocking before you can edit.
- **Choose a photo** by going down to the photo strip. Left and Right show each photo full-size. Back keeps your old selection. Select saves the photo and pauses rotation.
- **Rotate photos** cycles through Off, 1, 5, 10 and 30 minutes.
- **Show on Home** uses your photos as the background. Open a title to see its own artwork.
- **Start after** sets the inactivity timer. Use Left or Right to choose Off or 1, 3, 5, 10, 15, 30 or 60 minutes. A new installation starts at three minutes. An existing choice of Off stays off. The timer runs in Simply TV, never over a separate player. Pairing, password entry and some editing screens pause automatic display.
- **Brightness** dims the photo, clock and credits together. Press Left or Right to choose 0–10. The default is 7. The editor keeps its controls visible while you adjust the preview. Select shows it full-screen. At 0 the screen is black. At 10 there is no extra dimming. The TV’s hardware brightness and sleep settings stay unchanged.
- **Profiles & PIN** has a separate [idle lock](PERSONALISE.md#profiles-and-pin). When the profile timer expires during the screensaver, press Back to choose a profile.

When a different app is open, Fire OS can show its own screensaver. The controls above apply inside Simply TV.

| Pick a landscape | Show it behind your apps |
|---|---|
| [![Screensaver editor with clock preview and photo strip](images/screensaver-editor.png)](images/screensaver-editor.png) | [![A landscape selected for the home screen](images/wallpaper-home.webp)](images/wallpaper-home.webp) |

[![A beach landscape in ambient mode](images/ambient.png)](images/ambient.png)

## Photography

These eight photographs by **Romain Guy** are available under [CC0](https://creativecommons.org/publicdomain/zero/1.0/). The photographer and titles match entries in the [archived Chromecast backdrop list](https://github.com/dconnolly/chromecast-backgrounds/blob/master/backgrounds.json). The gallery is a curated selection. It does not connect to Google's live photo feed. The old Google image links have expired, so each bundled JPEG comes from the corresponding Wikimedia Commons file.

| Photograph and source | Original pixels | Included pixels |
| --- | ---: | ---: |
| [The Night is Coming](https://commons.wikimedia.org/wiki/File:The_Night_is_Coming_%286773732988%29.jpg) | 5445 × 3630 | [3840 × 2560](../assets/wallpapers/the-night-is-coming.jpg) |
| [Lone Pine Sunset](https://commons.wikimedia.org/wiki/File:Lone_Pine_Sunset.jpg) | 5276 × 3517 | [3840 × 2560](../assets/wallpapers/lone-pine-sunset.jpg) |
| [Tufa at Night](https://commons.wikimedia.org/wiki/File:Tufa_at_Night_%287499631506%29.jpg) | 5734 × 3672 | [3840 × 2459](../assets/wallpapers/tufa-at-night.jpg) |
| [Golden Gate Afternoon](https://commons.wikimedia.org/wiki/File:Golden_Gate_Afternoon.jpg) | 5616 × 3351 | [3840 × 2291](../assets/wallpapers/golden-gate-afternoon.jpg) |
| [Ripples](https://commons.wikimedia.org/wiki/File:Ripples_%288413223540%29.jpg) | 5726 × 3817 | [3840 × 2560](../assets/wallpapers/ripples.jpg) |
| [Sierra Heavens](https://commons.wikimedia.org/wiki/File:Sierra_Heavens_%284321245491%29.jpg) | 5117 × 3216 | [3840 × 2413](../assets/wallpapers/sierra-heavens.jpg) |
| [Bonzai Rock Sunset](https://commons.wikimedia.org/wiki/File:Bonzai_Rock_Sunset_%286899851215%29.jpg) | 5545 × 3540 | [3840 × 2452](../assets/wallpapers/bonzai-rock-sunset.jpg) |
| [Horseshoe Bend Sunset](https://commons.wikimedia.org/wiki/File:Horseshoe_Bend_Sunset_-_Flickr_-_romainguy.jpg) | 5516 × 5516 | [3840 × 3840](../assets/wallpapers/horseshoe-bend-sunset.jpg) |

## Display quality

All eight files are stored locally in the APK. Simply TV decodes a centred 3840 × 2160 region on compatible UHD outputs. Smaller previews and lower-resolution displays use sampled versions to conserve memory. No internet connection is needed for this gallery.

[Fire TV usually provides a 720p or 1080p interface](https://developer.amazon.com/docs/fire-tv/display-and-layout). When Android reports an active 4K mode with a lower-resolution interface, full-screen ambient mode requests a [separate 4K drawing surface](https://developer.android.com/reference/android/view/Display.Mode). Home and menus use the system's UI resolution. The device, TV, HDMI mode and memory limits determine the final output. The gallery uses the current output mode. You can separately test a supported mode under **Settings → Display & sound → Display**.
