# Changelog

All notable changes to RadioFilm Scanner. Newest first.
Format: [Keep a Changelog](https://keepachangelog.com). `versionCode` is shown in brackets.

## [Unreleased]
<!-- Add changes here as you make them; move them under a new version when you release. -->

## [1.13.0] (19) - 2026-12-24
### Added
- **HEIC photos open on Android 7 to 8.1**, for example photos sent from an iPhone. Those versions of Android cannot open HEIC by themselves, so the app now takes the file apart and has the phone's own video decoder decode it. No library and no permission was added. The photo keeps its full size, orientation, colours and lens details, and is kept in the scan as a high-quality JPEG. HEIC photos in a scan backup from a newer phone work too.
- On those phones the photo picker no longer greys out HEIC files.

### Changed
- If a HEIC photo is of a kind the phone cannot read (10-bit HDR photos, mostly), a message says so and tells you how to get it as JPEG.

## [1.12.0] (18) - 2026-12-22
### Fixed
- **Anonymised areas could slide off a name after re-cropping.** Areas are placed on the finished page, so changing the crop afterwards left them where they were. They now move with the crop and stay over the same names and IDs; an area the new crop leaves out is removed, and a message tells you.
- **Photos shared in from another app could end up inside a saved scan** that was open for editing. Sharing now always starts (or adds to) a new scan.
- Large anonymised areas get a stronger blur or bigger pixel blocks, so large print is not left readable.
- Imports clean up after themselves on errors, refuse files over 150 MB and say clearly when a HEIC photo needs Android 9 or newer.
- Saved scans whose list entry was lost (for example if the app was closed in the middle of saving) appear again as "Recovered scan" instead of staying hidden.
- Less work on the screen's thread when saving edits, after a retake of a saved scan, and when auto-delete removes scans from Settings.
- The camera records the focal length of the lens actually used for each shot, for phones that switch lenses.

### Added
- **Password-protected backups.** Export scans can encrypt the backup with a password (AES-256). Import asks for it.
- **Film and paper sizes for crops** (Crop > Film size): 14 × 17 in, 35 × 43 cm, 14 × 14 in, 11 × 14 in, 10 × 12 in, 24 × 30 cm, 8 × 10 in, 18 × 24 cm, A4 and Letter. Useful for photos without lens details, such as images forwarded through messaging apps.
- **Hide scans from recent apps** (Settings > Saving): a blank screen in the app switcher, and no screenshots.

### Changed
- Scans are excluded from Android's cloud backup and from phone-to-phone transfer (Android 12 and newer ignored the old setting for transfer). Use Export scans to move them.
- Shared copies are deleted from the app's cache after a day.
- PDFs no longer carry the scan's name inside the file; titles given keep non-English letters.
- Tests now fail the build when a check fails, run on every push, and the release workflow builds before the signing key is on the runner.

## [1.11.2] (17) - 2026-12-19
### Fixed
- **Cropped films came out too tall (or too wide).** To undo the camera's angle, the app has to work out the film's real shape from the four corners, and for that it needs the lens's focal length. It used to work that out from the corners too, but for the nearly straight-on photos a scanner takes, a pixel or two of error in a corner threw it far off, so pages were often stretched by 15 to 25%. The app now uses the real focal length: from the camera itself for photos it takes, from the photo's EXIF for imported photos, and a typical phone lens otherwise (the result barely depends on it). Scans you are still editing are corrected too.

## [1.11.1] (16) - 2026-12-15
### Fixed
- **Stretched viewfinder after returning to the camera.** When you come back to the camera (for example from the editor), Android rebuilds the viewfinder and, while doing so, silently resets the camera feed's size to the viewfinder's own size. If the camera was starting at that moment, the picture could be set up at the wrong shape and stay stretched until the app was restarted. The camera now opens only after the viewfinder has been drawn, and the feed size is set on the same thread the viewfinder uses, so the two can no longer collide.

### Added
- Settings > Capture resolution also shows the preview and viewfinder sizes, to help troubleshoot the camera on unusual phones.

## [1.11.0] (15) - 2026-12-12
### Added
- **Volume buttons take the photo** (Settings > Camera, on by default). One photo per press; holding the button does not fire again. A phone's dedicated camera button, if it has one, also works.
- **Auto-delete old scans** (Settings > Saving): Never, or after 30, 90, 180 days or 1 year since a scan was last saved. Choosing a period that already covers some scans asks first and says how many. Only the app's own saved scans are deleted; files exported to the Gallery or Downloads are never touched, and the scan you are editing is never deleted. This setting is not included in exported settings files, so importing settings can never start deleting scans.

### Fixed
- **Stretched viewfinder.** The viewfinder now takes its final shape before the camera feed starts, and if it is ever resized while the feed is running, the feed is quietly set up again at the right size. Previously the picture could stay stretched until the app was restarted.
- The camera no longer creates a new preview surface each time its feed is set up again.

## [1.10.2] (14) - 2026-10-31
### Fixed
- **Shutter delay.** The photo is now taken the moment you press the shutter:
  - the camera no longer restarts its focus search when the picture is already sharp (it used to wait up to 1.6 seconds), and waits at most 0.7 seconds when it does need to focus;
  - the shutter fires as your finger touches it, not when it lifts;
  - photos are written to storage on a separate thread, so a large photo being saved no longer holds up the next shot, and leaving the camera while a photo is saving no longer freezes the screen;
  - in Batch mode the shutter is ready for the next film as soon as the photo is captured, instead of after it is saved;
  - the shutter sound plays when the photo is taken, not after it is saved.
- The first photo after returning to the camera could rely on out-of-date focus information.

## [1.10.1] (13) - 2026-10-12
### Changed
- Requires Android 7.0 or newer (was 5.0), as Google Play's automatic protection needs. Phones on Android 5.0 to 6.0 can keep using version 1.10.0 from GitHub.

## [1.10.0] (12) - 2026-10-12
### Added
- **Retake.** *Retake* at the bottom of the editor (or in Preview) takes a new photo of just that page and puts it in the same place, so page numbers never change. The page keeps its filter, adjustments, rotation, split and anonymised areas; the edges are found again for the new photo.
- **Preview.** *Next* at the bottom of the editor opens a full-screen Preview of the finished pages. Swipe left and right like a gallery, pinch to zoom, tap a thumbnail to jump. Tools below: Crop, Filters, Anonymise (open the editor on that page), Rotate, Retake, Delete; *Reorder* at the top moves pages by dragging. Then **Export**. The flow is now Scan > Edit > Preview > Export.
- Smoother page changes. The editor keeps recent photos in memory and prepares the next and previous page in the background, so swiping between pages no longer flashes blank; Preview does the same for finished pages, rotates instantly, and animates deleting a page.
- **Export and import scans.** Settings > Backup (or the backup button in Saved scans) saves every saved scan, with its original photos and all edits, to one .zip file, and restores it on another phone or the other version of the app (GitHub or Google Play). Importing the same file twice does not create duplicates.

## [1.9.1] (11) - 2026-09-28
### Changed
- New app icons for RadioFilm Scanner and DocScanner, fitted to every launcher shape, with a monochrome version for themed icons on Android 13 and newer. Source artwork is in `docs/icons/`.
- Prepared for Google Play. When installed from Google Play, **Check for updates** opens the app's Play Store page instead of GitHub (the two copies are signed differently and cannot update each other), and the donation link is not shown. Copies installed from GitHub behave exactly as before.

## [1.9.0] (10) - 2026-09-28
### Removed
- Monitor Mode (added in 1.8.0). It did not reliably reduce moiré in real photos of screens, so it has been taken out rather than left in as an unreliable option. Scans that had it turned on open normally without it; all other edits are kept.

## [1.8.0] (9) - 2026-09-27
### Added
- **Monitor Mode** for photos of a screen: reduces moiré (rainbow ripples) with Off / Low / Medium / High or a custom intensity. It is its own layer, so filters, adjustments, crop, rotate and anonymise all still apply; included in undo, redo, reset and "Apply to all".
- **PDF options** with a live page preview: page size (Fit to image, A4, A3, Letter), margins (None, Small, Medium, Large) and file size (Original, Balanced, Smaller), with an estimated PDF size. Applies only to PDFs.
- **Saved scans search and filters**: live search by name, date filters (Today, Yesterday, Last 7/30 days, This month, This year, custom range), removable filter chips, a match count, and sorting (newest, oldest, name A-Z / Z-A) that is remembered.
- **Layout** for saved scans: choose pages, arrange them in a grid (Auto, 1x2 ... 3x3 or custom) with orientation, spacing, margins, border, background and page numbers, preview live, and export as JPEG or PNG. The saved scan is not changed.
### Changed
- Screens with a text field now stay visible above the keyboard.

## [1.7.0] (8) - 2026-09-26
Includes the 1.6.0 test build (7), which was not published separately.
### Added
- **DocScanner** identity: switch the app's name, launcher icon and save folders between RadioFilm Scanner (films, radiology) and DocScanner (everyday documents) in Settings > Appearance.
- Anonymise tools: black box, **blur** and **pixelate**.
- **Undo / Redo** for crop, rotate, filters, adjustments, split and anonymise; **Reset** in each tool and "Reset all edits" for a page.
- Pinch-to-zoom, two-finger pan and double-tap in crop mode; two-finger pan in the page view.
- "HOLD STEADY" prompt with a filling ring before auto-capture.
- Resume or discard an unfinished scan after the app was closed unexpectedly.
- Progress bars for export and import; estimated file size and free space on the save sheet; low-storage warning in the camera.
- Where files are saved: shown on the save sheet, after saving, in Saved scans and in Settings.
- About screen: story, privacy, links, check for updates (opens the latest release in the browser; the app still has no internet permission), and Buy me a coffee.
### Changed
- Targets Android 16 (API 36): edge-to-edge layout and the new back gesture system.
- Exports are built in strips, roughly halving peak memory; PDF pages go through temporary files.
- The camera no longer restarts when a tablet rotates, and the page outline glides smoothly instead of jumping.
### Fixed
- Viewfinder that was sometimes stretched: the preview's picture size is now restored whenever the view is resized.

## [1.5] (6) - 2026-09-25
### Fixed
- Stretched or sideways viewfinder on tablets whose natural orientation is landscape (e.g. Xiaomi Pad 6).
- Viewfinder that looked stretched for a moment on phones when opening or returning to the camera.
- App shown in a narrow portrait strip ("letterboxed") on tablets held in landscape.
### Added
- Tablets rotate freely, with a landscape camera layout (tools left, shutter right).
- Settings → Camera → Viewfinder rotation, a manual override for unusual devices.
### Changed
- Opted out of Android's camera-compatibility rotation; the app rotates its own preview.
- The editor keeps the current page and tool when the screen turns; exports lock rotation until done.
- The save sheet is a centred card on tablets.

## [1.4] (5) - 2026-09-25
### Added
- One full-screen editor from capture to save: thumbnail strip, "+" to add pages, Save in the top bar.
- Rearrange screen, offered only when a scan has two or more pages.
- Name suggestion sets (Radiology, Documents, General with smart words), customisable in Settings, with your own words.
- Suggestions when renaming saved scans.
- Accent colour setting (8 colours).
- Export and import of all settings.
### Changed
- Batch mode opens the editor in crop mode at the first new page.
- Save and Share are in one sheet; format tiles are icon-only.
### Removed
- Separate review and preview screens (merged into the editor).

## [1.3] (4) - 2026-09-25
### Added
- File name suggestions on the save sheet; file naming settings.
- Full Settings screen; preferred save format with "Ask every time".
- Preview before saving with drag-to-reorder.
- Smoother animations: finger-following page swipes, screen transitions, slide-up sheets.
### Fixed
- Editing a saved scan no longer merges it with other scans; each opens in its own workspace.

## [1.2] (3) - 2026-09-25
### Added
- Saved scans: saved batches move there and a new scan starts.
- Swipe between pages in the editor.
- "Apply to all" for filters and adjustments.
### Changed
- The editor opens in crop mode; cropping moved into the editor.
- Default filter is "No effects".

## [1.1] (2) - 2026-09-25
### Fixed
- Blank review screen: pages were hidden by a layout bug.
### Changed
- Several imported photos are cropped one after another.
- App renamed to RadioFilm Scanner.

## [1.0] (1) - 2026-09-25
### Added
- Full-resolution Camera2 capture, live edge detection, auto-capture, single and batch modes.
- Crop with magnifier and edge snapping; true-aspect perspective correction.
- 11 filters including X-ray enhance and X-ray detail; brightness, contrast, sharpness.
- Rotate, split multi-slice films into panels, hide patient details.
- Export to JPEG, PNG or PDF; share; gallery and share-to-app import.
