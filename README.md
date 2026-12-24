# RadioFilm Scanner

**A small, private, offline document scanner for Android, built around CT and MRI films.** Also available as **DocScanner** for everyday paperwork: same app, your choice of name and icon.

Photograph a film on a lightbox (or a report, a prescription, a whiteboard), and the app finds the edges, straightens the perspective, enhances it, and saves a clean full-resolution JPEG, PNG or PDF. No account, no cloud, no ads. The app does not even request internet access.

![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84) ![Targets Android 16](https://img.shields.io/badge/targets-Android%2016-3DDC84) ![APK size](https://img.shields.io/badge/APK-~380%20KB-blue) ![No internet permission](https://img.shields.io/badge/internet%20permission-none-success) ![Version](https://img.shields.io/github/v/release/jemishmayani/RadioFilm-Scanner?label=version&color=orange)

<p align="center">
  <img src="docs/camera.jpg" width="24%" alt="Camera with live edge detection">
  <img src="docs/crop.jpg" width="24%" alt="Crop with edge snapping">
  <img src="docs/filters.jpg" width="24%" alt="Filters">
  <img src="docs/save.jpg" width="24%" alt="Save sheet with name suggestions">
</p>

## Why this exists

Microsoft Lens was the simple scanner many of us relied on for years. Microsoft retired it in 2026: it was pulled from the app stores on February 9, new scans stopped working after March 9, and users were pointed to OneDrive and the Microsoft 365 Copilot app instead.

RadioFilm Scanner is a replacement that does the one job well: a fast camera-to-file flow, strong edge detection on backlit films, filters made for X-ray and CT/MRI films, and files that stay on your phone.

## Two names, one app

| | **RadioFilm Scanner** | **DocScanner** |
|---|---|---|
| Best for | CT, MRI and X-ray films on a lightbox; radiology reports | Everyday paperwork: reports, prescriptions, bills, forms, notes, whiteboards |
| Name suggestions | Radiology: modality, body part, technique, side and view | Documents and General: document type, people and places, topics |
| Saves to | `Pictures/RadioFilm Scanner`, `Download/RadioFilm Scanner` | `Pictures/DocScanner`, `Download/DocScanner` |

Every feature is available in both. Switch any time in **Settings > Appearance > App name and icon**; it changes the name and icon on your home screen, the folders new files are saved in, and (optionally) the name suggestions. After switching, add the new icon from the app drawer if the old one disappears from your home screen. Android's own app settings keep listing the app as "RadioFilm Scanner".

## Features

### Capture
- **Full-resolution capture.** Uses the largest photo size the camera offers, including high-resolution modes, at JPEG quality 100 with high-quality noise reduction and sharpening.
- **Live edge detection** with an outline that glides smoothly with the page, plus optional **auto-capture** with a "HOLD STEADY" prompt and a ring that fills as the shot steadies.
- **Single or Batch mode.** Review each photo right away, or shoot a stack of films and review at the end.
- Tap to focus, flash off / auto / on / torch, framing grid. **Volume buttons work as the shutter** (can be turned off).
- **Import** one or many photos from the gallery, or share images into the app from any other app. HEIC photos (the iPhone's format) work on every supported version; Android 7 to 8.1 cannot open them, so there the app does it with the phone's own video decoder.
- **Tablets** turn freely with a landscape camera layout, without restarting the camera; phones stay in portrait.

### Crop and edit (one full-screen editor)
- Opens in **crop mode** with the detected edges. Drag a corner or a whole edge; a magnifier shows the pixels under your finger, and handles **snap to the nearest film or paper edge**. Pinch to zoom, pan with two fingers, double-tap to zoom in or back to fit.
- **Perspective correction with true aspect ratio**, so results are not squashed, using the phone's real lens. For photos without lens details (for example images forwarded through messaging apps), set the crop to a standard **film or paper size** (14 × 17 in, 35 × 43 cm, 10 × 12 in, A4 and more).
- **Undo and redo** for every edit, **Reset** in each tool, and "Reset all edits" to return a page to the original photo. Editing is non-destructive: the original photo is never changed.
- **Thumbnail strip** to jump to any page, swipe between pages, and **+** to add pages.
- **Retake** any page: one new photo goes back into the same place, so page numbers never change, and the page keeps its filter, adjustments and anonymised areas.
- **Preview** before export: swipe through the finished pages like a gallery, pinch to zoom, rotate, retake, delete or reorder them, or jump back to crop, filters or anonymise. The flow is Scan > Edit > Preview > Export.
- **11 filters:** No effects, Auto, Pro color, Grayscale, **X-ray enhance**, **X-ray detail**, Negative, High contrast, Brighten, Whiteboard, B&W document. Brightness, contrast and sharpness, with **Apply to all** pages.
- Rotate, **split multi-slice films into panels** (up to 8 x 8, each saved as its own image), and duplicate a page to crop a second area.
- **Anonymise** patient details with a **black box**, **blur** or **pixelate** before sharing. Black box is the safest choice for names and IDs. Anonymised areas stay on the same content if you change the crop later.

### Save and share
- **JPEG, PNG (lossless) or multi-page PDF**, always rendered from the full-resolution original, with a progress bar.
- The save sheet shows **where the files will go**, the **estimated size** and your **free space**, and warns before you run out.
- **Name suggestions** while saving and renaming: date pieces and styles, recent names, and customisable sets for radiology, documents and general use (including smart words such as weekday, page count and an automatic counter).
- **PDF options** with a live page preview: page size (Fit to image, A4, A3, Letter), margins (None to Large) and file size (Original quality, Balanced, Smaller file), with an estimated PDF size. These settings only affect the PDF.
- Choose a preferred format in Settings, or be asked every time. Share directly from the same sheet.

### Saved scans
- Every saved batch is kept with a cover image: view it, share it again, rename it or delete it. Each shows where its files were saved.
- **Edit a saved scan in its own workspace.** Its pages are never mixed with other scans, and saving again updates that same scan.
- **Search, filter and sort** large collections: live search by name, date filters (Today, Yesterday, Last 7 or 30 days, This month, This year, or a custom range), removable filter chips with a match count, and sorting by date or name.
- **Layout**: pick pages from a saved scan and place them on one image (a contact sheet) in a grid such as 1x2, 2x2 or 3x3, with orientation, spacing, margins, borders, background and page numbers, previewed live and exported as JPEG or PNG. The saved scan itself is not changed.
- If the app is closed unexpectedly mid-scan, it offers to **resume or discard** the unfinished pages next time.

### Settings
- Save format, output size limit, JPEG quality, and where files go.
- File naming and fully customisable name suggestion sets.
- App name and icon (RadioFilm Scanner or DocScanner) and accent colour.
- **Export and import scans**: every saved scan, with its original photos and all edits, in one file, optionally **protected with a password** (AES-256 encryption). Use it to move scans to a new phone or between the GitHub and Google Play versions.
- **Auto-delete old scans** after 30, 90, 180 days or a year (off by default), so patient images do not pile up on the phone. Exported files are never touched.
- **Export and import all settings** to a file.
- Camera: auto-capture, edge snap, grid, shutter sound, and a viewfinder rotation override for unusual devices.
- **Check for updates** (see below).

### Privacy
- No internet permission, no account, no analytics, no ads.
- Scans are excluded from Android's cloud backup and phone-to-phone transfer; move them on purpose with Export scans.
- Optional **Hide scans from recent apps**: a blank screen in the app switcher and no screenshots.
- Permissions: camera, plus storage on Android 9 and older (for saving to the gallery).
- Links in the app (source code, updates, donations) open in your browser; the app itself cannot connect to anything.

## Where your files are saved

| Format | Folder |
|---|---|
| JPEG and PNG images | `Pictures/RadioFilm Scanner` (or `Pictures/DocScanner`), visible in your Gallery |
| PDF documents | `Download/RadioFilm Scanner` (or `Download/DocScanner`), visible in your Files app |

The app also keeps its own copy of each saved scan (in **Saved scans**) so you can edit it again later.

## Install and update

1. Download the latest `RadioFilm-Scanner-v*.apk` from [Releases](../../releases).
2. Open it on your phone and allow "Install unknown apps" for your browser or file manager when asked.
3. If Play Protect warns about an unknown developer, choose **Install anyway**.

**Updating:** install the new APK over the old one; your saved scans and settings are kept. In the app, **Settings > Check for updates** shows your version and opens the latest release here, because the app has no internet access of its own.

Works on Android 7.0 and newer, on any processor (the APK contains no native code). After updating to 1.7.0, if the home-screen icon disappears, add it again from the app drawer.

## Support the project

- [Buy me a coffee](https://buymeacoffee.com/jemishmayani)
- Star the repository, and share it with colleagues who scan films or paperwork.
- [Report a problem or suggest a feature](../../issues/new).

## Build from source

The project uses no Gradle: a single script calls the Android SDK tools directly, which keeps the APK small.

**You need:**
- A JDK (17 or 21) with `javac` and `jar` on your PATH.
- The Android SDK with build-tools and one platform, for example:
  ```bash
  sdkmanager "build-tools;36.0.0" "platforms;android-36"
  ```
- Your signing key (see [docs/RELEASING.md](docs/RELEASING.md)).

**Build:**
```bash
cp signing.env.example signing.env   # then edit: key path, alias, passwords
./build.sh                           # -> dist/RadioFilm-Scanner-v<version>.apk
./build.sh --play                    # -> dist/RadioFilm-Scanner-v<version>.aab (needs BUNDLETOOL)
```
`build.sh` looks for the SDK in `ANDROID_HOME` (or `ANDROID_SDK_ROOT`) and uses the platform that matches `targetSdkVersion` (android-36), so a preview platform on your machine is never picked by accident. You can also set `BUILD_TOOLS` and `ANDROID_JAR` yourself. `--unsigned` builds without the key and `--sign-only` signs afterwards. On Windows, run it from Git Bash or WSL.

Released APKs are compiled against the android-36 platform and target Android 16 (API 36); features newer than Android 7 are reached safely at run time.

## Tests

The image-processing core is plain Java and is tested on the desktop:

```bash
./test/run-tests.sh
```

Every test fails the run (and CI) when a check fails. They cover edge detection, corner and edge snapping, aspect-ratio estimation, filters, viewfinder orientation maths for phones and tablets, the anonymise effects, PDF page and layout geometry, Saved scans search and date filters (including day, month and year boundaries), the PDF writer's file structure, password-protected backups (including wrong passwords and damaged files), anonymised areas following a new crop, standard film sizes, reading HEIC photos (tiles, turning, colour coding and 6,000 damaged files), and a pixel-by-pixel check that the memory-saving strip renderer matches a single-piece render exactly.

Opening HEIC photos needs a phone's decoder, so `test/device/run.sh` tests that on a connected phone or emulator; the `heic-device` workflow runs it on virtual phones with Android 7, 8 and 8.1.

## Project structure

```
AndroidManifest.xml
build.sh                     build + sign without Gradle (APK, or --play for the .aab)
src/com/filmscan/core/       pure-Java imaging: edge detection, snapping, perspective,
                             filters, anonymise effects, PDF writer, HEIC file reader
                             and page/layout geometry (desktop-testable)
src/com/filmscan/app/        Android app: camera, editor, rearrange, saved scans,
                             settings, name suggestions, export, PDF options,
                             layout, about
res/                         vector icons, two launcher icons, themes, animations
test/                        desktop tests, and test/device for a phone or emulator
docs/RELEASING.md            versioning and release checklist
CHANGELOG.md                 what changed in each version
```

## Versions

See [CHANGELOG.md](CHANGELOG.md) for the history and [docs/RELEASING.md](docs/RELEASING.md) for how versions are numbered and released.

## Disclaimer

RadioFilm Scanner is a scanning and sharing tool, **not a medical device**. Scans are for records and communication; make diagnostic decisions from the original films or the original digital images.

## Credits

Built by a neurosurgery resident, with Claude as coding partner. Icons: [Material Design Icons](https://pictogrammers.com/library/mdi/) by Pictogrammers, used under their free open-source license.

## License

See [LICENSE](LICENSE).
