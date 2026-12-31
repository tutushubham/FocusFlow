# Design

Figma file: none (Starter plan is read-only); screen specs are markdown. Requirement IDs (G1 to G7) are in `product.md`.

## Design language
FocusFlow's blue seed (`#2060DF`) and shape scale on the factory's `designsystem` theme; system font; light and dark, no wallpaper colours. Keep and toss are always an icon plus a word, never colour alone (keep: check, "Keep"; toss: bin, "Toss"). Components come from `designsystem` (`EmptyState`, `ConfirmSheet`); the `disclosure` sheet is used before the permission request. Custom components, each with its reason: `AlbumCard` (cover, count, size, progress: no shared equivalent), `SwipeDeck` (the product's core gesture), `ReviewGrid` (cells with a mark overlay). The parts every screen shares are in `core:ui`: `BackBar`, `Loading`, `Failed`. Move any of them to `android-libs` when a second use appears.

Every screen: edge-to-edge with system-bar insets, window size classes (compact, medium, expanded) via `adaptive` and foldable hinge safety (neither built yet; layouts follow the width they get), portrait and landscape, text up to 200 percent, touch targets 48dp or more, TalkBack labels, reduced motion replaces fling and fade with a short cross-fade, right-to-left mirrors layout but not photos, nor the deck, whose swipes do not mirror.

## Flows
```mermaid
flowchart TD
  A[Onboarding, first run] --> L[Albums]
  L --> B{Photo access?}
  B -- none --> E1[Explainer G1] -- accept --> P[System permission]
  P -- granted --> L
  P -- selected only --> L2[Albums, limited banner]
  P -- denied --> D[Denied state: ask again or App Info]
  B -- granted --> K[Deck]
  K --> R[Review]
  L -- marks anywhere --> R2[Review, every album]
  R2 -- confirm --> S
  R -- confirm --> S[System confirmation]
  S -- confirmed --> Z[Report above the grid]
  S -- cancelled --> R
  R -- back --> K
  Z --> K
  L --> T[Settings]
```
Back: Deck, Review and Settings go back one step; Albums exits. A deck left mid-album is saved on every swipe (G4), so back and process death lose nothing. Review is never shown with an empty set (the deck's Review button is disabled at zero).

## Screen: photo access explainer (G1)
**Purpose:** say why access is needed before the system dialog, just in time (on first entry to Albums, not at launch).
**Layout:** the `disclosure` sheet over Albums: title, short body, "Allow access" (primary), "Not now".
**Wording:** title "Let Keep or Toss see your photos and videos". Body "To show your albums, photos and videos so you can pick what to keep. They never leave your phone. Nothing is deleted until you review it and confirm."
**States:**
- Declined ("Not now"): Albums shows the denied state; no further prompt.
- Denied once by the system: "Allow access" asks again.
- Denied permanently: button becomes "Open settings" (App Info), text "Photo access is off. Turn it on in Settings to see your albums."
- Selected photos only (Android 14+): Albums opens with the limited banner.
**Accessibility:** focus starts at the title; back equals "Not now".
**Acceptance:** the system dialog never appears before "Allow access"; no `INTERNET` permission (G7).

## Screen: Albums (G2)
**Purpose:** choose an album; see progress.
**Layout:** top bar "Albums" with a settings action. A "Sort" button under the title offers Newest (default), Total size, Item count and Average item size, the largest first; the choice is kept. Compact: one column; medium and expanded: grid of 2 to 4 columns by width. Each `AlbumCard`: cover, name, "1,204 items · 3.4 GB", progress bar with "312 of 1,204 reviewed" ("Not started" at zero). A finished album shows "All reviewed"; tapping it opens the deck's summary, which offers "Start over". An album with marks shows "7 marked to toss", and sorted by average item size each card also shows "2.8 MB each on average". While anything is marked, a full-width button under the list reads "Review 38 marked · 412 MB" and opens Review for every album.
**States:**
- Loading: a spinner; TalkBack "Loading albums".
- Choices reset (Android rebuilt its media database): a notice with "OK" says so and that nothing was removed.
- Empty: `EmptyState` "No photos found. Photos you take will show up here."
- Denied: `EmptyState` "Keep or Toss needs photo access to show your albums." with "Allow access" or "Open settings".
- Limited: banner "Showing only the photos you selected. Allow all photos to see every album." with "Change". Counts reflect the selection.
- Error: `EmptyState` "Couldn't read your photos" with "Retry".
- Large (5,000+ items): the gallery is read off the main thread, with the loading state until it is done.
**Interaction:** tap opens the deck at the saved position; the list updates itself when the gallery changes.
**Accessibility:** a card reads "Camera, 1,204 items, 3.4 gigabytes, 312 reviewed"; progress has a progress role; the card is one target of 48dp or more.
**Acceptance:** progress matches stored progress; the limited banner shows exactly when access is partial.

## Screen: Deck (G3, G4)
**Purpose:** decide one photo or video at a time.
**Layout:** top bar: back, album name, "42 of 1,204". Centre: the current item filling the space, the next peeking beneath. A photo is decoded from the file at the size of the card, so it is sharp; a video's poster is the system thumbnail. Bottom row: Toss (bin, "Toss"), Undo (icon and "Undo", always visible), Keep (check, "Keep"); below, "Review (7 to toss)" across the width, disabled at zero. Toss, Undo and Keep are the same size. Wide and short: buttons at the sides, all one width.
**Gesture:** swipe left toss, right keep; a tinted edge plus the word "Toss" or "Keep" appears while dragging; release past 30 percent of the width commits, as does a flick in that direction; otherwise, or flicked back, it springs back. The card leaves in under 0.2 seconds while the one beneath grows into place. Buttons do the same with the same animation, so swipe is never the only way. Vertical drags do nothing. A committed card is felt once, unless haptics are off in Settings.
**Wording:** counter "42 of 1,204"; the last decision shows as "Tossed. 41 left"; nothing here says "deleted".
**States:**
- Zoom: tapping a photo opens it over the whole screen; pinch or double-tap to look closer.
- Start over: also in the top bar's menu once something has been decided.
- Details: a line on the card with the date, size and, for a video, the length.
- Swipes that start near the screen edge decide the card instead of going back (Android limits how much of the edge an app may claim).
- Video that cannot play: "Can't play this video" over the poster.
- Loading item: a spinner on the card, never a blank card.
- Video (a reel inside the card): the top card plays by itself, muted, and loops; the whole frame is shown, not cropped; poster until the first frame. Tap turns sound on or off, and the choice holds for the videos that follow; press and hold pauses. Buttons: pause/play bottom left, sound bottom right; a thin progress bar along the bottom. It keeps playing while dragged. Muted, other audio keeps playing. With animations off nothing autoplays. Leaving the app stops it.
- Item gone (removed by another app): skipped with the notice "1 item is gone and was skipped", which stays until the next decision. An item removed in Review is not announced.
- Undo: reverses the last decision of this session and returns that item; disabled at the start.
- End of album: a column of equally sized buttons under the summary card "All 1,204 reviewed. 38 marked to toss." with "Review" and "Back to albums"; at zero marked: "Nothing marked to toss." and "Back to albums". "Undo" stays while there is something to undo. "Start over" forgets every choice in the album, marks included, after a `ConfirmSheet` that says no photo or video is removed.
- Resume: reopening continues at the first undecided item, label "Continuing where you left off" for 3 seconds; not on a finished album.
- Process death: position and marks restored from storage.
- Unreadable item: card "Can't open this item"; Keep and Toss still work.
**Accessibility:** the buttons read as their words, "Toss", "Undo" and "Keep", and the card as "Photo" or "Video"; TalkBack users act through the buttons and custom actions on the card; each decision announces "Tossed. 41 left". Focus order: item, Toss, Undo, Keep, Review (with the buttons at the sides: Toss, item, Undo, Keep, Review). Reduced motion: the card fades out instead of flying off. Edge tint and words reach 4.5:1 contrast.
**Acceptance:** Review's set equals what the user tossed minus undos; every decision persists before the next card shows, also when the screen closes while the card is still leaving.

## Screen: Review (G5)
**Purpose:** the last look before anything leaves the phone. From a deck it covers that album; from Albums, every album with marks, each under a header "Camera · 7 to toss", and "Back to deck" reads "Back to albums".
**Layout:** top bar "Review", subtitle "38 items to toss · 412 MB". Grid (3 columns compact, up to 6 expanded), every cell with a check badge; tap puts it back to keep; long-press previews full size (a photo can be zoomed, a video plays). After a move to the trash the report offers "Restore from trash". The overflow menu has "Start over": after a confirmation every choice in the albums shown is forgotten and the screen goes back. Bottom bar: "Move 38 to trash" (primary); "Delete permanently" only in the overflow menu.
**Wording:** under the header "Trashed items stay on your phone for about 30 days before they free space." (hidden once the report of a move to the trash says it). Permanent delete uses `ConfirmSheet`: "Delete 38 items permanently? This frees about 412 MB and can't be undone." with "Delete permanently" and "Cancel".
**States:**
- All put back: primary reads "Nothing selected", disabled; "Back to deck".
- Over the batch limit (2000): sent in batches; "Done in 2 steps" shown before the first system confirmation.
- Item gone since marking: dropped with a notice.
- Process death: set restored.
- Waiting on the system dialog: screen inert, progress and "Waiting for confirmation".
- Cancelled in the system dialog: back here, set unchanged, message "Nothing was removed."
**Accessibility:** a cell reads "Photo, marked to toss, double tap to keep it"; counts update in a live region; the permanent action is two steps away and has no colour-only cue.
**Acceptance:** the set sent to the system request equals the ticked set; cancel leaves everything and the marks; permanent delete is never the default or the primary.

## Report after a removal (G6)
**Purpose:** report what really happened.
**Layout:** not a screen of its own: a text above the Review grid, brought into view, with what is still marked below it. Back leads to the deck.
**Wording (never more than happened):**
- Trash: "38 items moved to trash. 412 MB is freed when the trash is emptied, or after about 30 days."
- Permanent: the number deleted and the size freed.
- Partial: a line each for what was removed, not removed, already gone, and could not be checked.
**Accessibility:** announced as a live region.
**Acceptance:** numbers equal what the system reported, not what was requested.

## Screens: Settings, Help, About
**Settings:** theme, "Vibrate on swipe", rows "Help" and "About", then "Keep or Toss uses no network and no account." The app's own screen: the `settings` library's also has Sound, which nothing here uses.
**Help** (`settings` library): topics "Swiping", "Removing and restoring", "Photo access and privacy"; each a list of questions with answers.
**About** (`settings` library): name, version (tap to copy), maker, "Report a problem" (opens the issue page), the privacy statement with a "Privacy policy" button, licences, and "Terms of use". Links open in the browser; with none, the address is shown.
**Accessibility:** questions are headings; every row is 48dp or more.

## Open assumptions and questions
- The 30 percent commit threshold, the flick speed and the 3-second resume label are starting values; tune on the phone.
- The 2000-item batch limit and the 30-day trash lifetime are platform facts to verify on the device; the app promises neither as fixed.
- Whether Albums can offer "add more photos" under selected-photos access depends on the platform; the engineer reports what the device does.
- Videos are in v1 (framing record); if playback grows the deck card, the engineer may split it.
