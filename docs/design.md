# Design

Figma file: none (Starter plan is read-only); screen specs are markdown. Requirement IDs (G1 to G7) are in `product.md`.

## Design language
FocusFlow's blue seed (`#2060DF`) and shape scale on the factory's `designsystem` theme; system font; light, dark and dynamic colour. Keep and toss are always an icon plus a word, never colour alone (keep: check, "Keep"; toss: bin, "Toss"). Components come from `designsystem` (`EmptyState`, `StateCard`, `ResultCard`, `ConfirmSheet`, `AdaptiveScaffold`, `TwoPane`); the `disclosure` sheet is used before the permission request. Custom components, each with its reason: `AlbumCard` (cover, count, size, progress: no shared equivalent), `SwipeDeck` (the product's core gesture), `MediaThumb` (grid cell with a mark overlay). Move any of them to `android-libs` when a second use appears.

Every screen: edge-to-edge with system-bar insets, window size classes (compact, medium, expanded) via `adaptive`, foldable hinge safe, portrait and landscape, text up to 200 percent, touch targets 48dp or more, TalkBack labels, reduced motion replaces fling and fade with a short cross-fade, right-to-left mirrors layout but not photos.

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
  R -- confirm --> S[System confirmation]
  S -- confirmed --> Z[Result]
  S -- cancelled --> R
  R -- back --> K
  Z --> L
  L --> T[Settings]
```
Back: Deck, Review and Settings go back one step; Result goes to Albums; Albums exits. A deck left mid-album is saved on every swipe (G4), so back and process death lose nothing. Review is never shown with an empty set (the deck's Review button is disabled at zero).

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
**Layout:** top bar "Albums" with a settings action. Compact: one column; medium and expanded: grid of 2 to 4 columns by width. Each `AlbumCard`: cover, name, "1,204 items · 3.4 GB", progress bar with "312 of 1,204 reviewed" ("Not started" at zero). A finished album shows "All reviewed" with a check; tapping offers "Review again" (resets progress after a confirm).
**States:**
- Loading: a spinner; TalkBack "Loading albums".
- Empty: `EmptyState` "No photos found. Photos you take will show up here."
- Denied: `EmptyState` "Keep or Toss needs photo access to show your albums." with "Allow access" or "Open settings".
- Limited: banner "Showing only the photos you selected. Allow all photos to see every album." with "Change". Counts reflect the selection.
- Error: `EmptyState` "Couldn't read your photos" with "Retry".
- Large (5,000+ items): the gallery is read off the main thread, with the loading state until it is done.
**Interaction:** tap opens the deck at the saved position; the list updates itself when the gallery changes. Progress and the tap arrive with the deck.
**Accessibility:** a card reads "Camera, 1,204 items, 3.4 gigabytes, 312 reviewed"; progress has a progress role; the card is one target of 48dp or more.
**Events:** `albums_viewed(count)`, `album_opened(items, resumed)`.
**Acceptance:** progress matches stored progress; the limited banner shows exactly when access is partial.

## Screen: Deck (G3, G4)
**Purpose:** decide one photo or video at a time.
**Layout:** top bar: back, album name, "42 of 1,204". Centre: the current item filling the space, the next peeking beneath. Bottom row: Toss (bin, "Toss"), Undo (icon and "Undo", always visible), Keep (check, "Keep"); below, text button "Review (7 to toss)", disabled at zero. Expanded width: deck left, side panel with counts and Review right (`TwoPane`). Landscape compact: buttons at the sides.
**Gesture:** swipe left toss, right keep; a tinted edge plus the word "Toss" or "Keep" appears while dragging; release past 40 percent of the width commits, otherwise springs back. Buttons do the same with the same animation, so swipe is never the only way. Vertical drags do nothing.
**Wording:** counter "42 of 1,204"; a tossed item shows "Marked to toss"; nothing here says "deleted".
**States:**
- Loading item: blurred placeholder, never a blank card.
- Video: poster frame with a play badge; tap plays inline with controls; swiping pauses it; no autoplay.
- Item gone (removed by another app): skipped with the notice "1 photo is gone and was skipped".
- Undo: reverses the last decision of this session and returns that item; disabled at the start.
- End of album: summary card "All 1,204 reviewed. 38 marked to toss." with "Review" and "Back to albums"; at zero marked: "Nothing marked to toss." and "Back to albums" only.
- Resume: reopening continues at the first undecided item, label "Continuing where you left off" for 3 seconds.
- Process death: position and marks restored from storage.
- Unreadable item: card "Can't open this photo"; Keep and Toss still work.
**Accessibility:** labels "Toss this photo", "Keep this photo", "Undo last decision"; TalkBack users act through the buttons and custom actions on the card; each decision announces "Tossed. 41 left". Focus order: item, Toss, Undo, Keep, Review. Reduced motion: the card fades out instead of flying off. Edge tint and words reach 4.5:1 contrast.
**Events:** `deck_decision(kind, source: swipe|button)`, `deck_undo`, `deck_review_opened(marked)`.
**Acceptance:** Review's set equals what the user tossed minus undos; every decision persists before the next card shows.

## Screen: Review (G5)
**Purpose:** the last look before anything leaves the phone.
**Layout:** top bar "Review", subtitle "38 photos to toss · 412 MB". Grid of `MediaThumb` (3 columns compact, up to 6 expanded), every cell with a check badge; tap puts it back to keep; long-press previews full size. Bottom bar: "Move 38 to trash" (primary); "Delete permanently" only in the overflow menu.
**Wording:** under the header "Trashed photos stay on your phone for about 30 days before they free space." Permanent delete uses `ConfirmSheet`: "Delete 38 photos permanently? This frees about 412 MB and can't be undone." with "Delete permanently" and "Cancel".
**States:**
- All put back: primary reads "Nothing selected", disabled; "Back to deck".
- Over the batch limit (2000, to verify): sent in batches; "Done in 2 steps" shown before the first system confirmation.
- Item gone since marking: dropped with a notice.
- Process death: set restored.
- Waiting on the system dialog: screen inert, progress and "Waiting for confirmation".
- Cancelled in the system dialog: back here, set unchanged, message "Nothing was removed."
**Accessibility:** a cell reads "Photo, marked to toss, double tap to keep it"; counts update in a live region; the permanent action is two steps away and has no colour-only cue.
**Events:** `review_opened(count, bytes)`, `review_untick`, `review_confirmed(kind)`, `review_cancelled`.
**Acceptance:** the set sent to the system request equals the ticked set; cancel leaves everything and the marks; permanent delete is never the default or the primary.

## Screen: Result (G6)
**Purpose:** report what really happened.
**Layout:** `ResultCard` with headline and figure; "Back to albums" (primary), "Keep going" (next unfinished album, if any).
**Wording (never more than happened):**
- Trash: "38 photos moved to trash" and "412 MB will be freed when the trash is emptied or after about 30 days."
- Permanent: "38 photos deleted" and "412 MB freed."
- Partial: "35 of 38 photos moved to trash. 3 couldn't be moved."
- Failure: `StateCard` "Nothing was removed. Something went wrong." with "Try again" and "Back to albums".
**Accessibility:** the headline is a heading announced on arrival; figures carry units in words.
**Events:** `result_shown(kind, requested, done, bytes)`.
**Acceptance:** numbers equal what the system reported, not what was requested.

## Screen: Settings (built)
Theme and haptics from the `settings` library. Add the line "Keep or Toss uses no network and no account."

## Open assumptions and questions
- The 40 percent commit threshold and the 3-second resume label are starting values; tune on the phone.
- The 2000-item batch limit and the 30-day trash lifetime are platform facts to verify on the device; the app promises neither as fixed.
- Whether Albums can offer "add more photos" under selected-photos access depends on the platform; the engineer reports what the device does.
- Videos are in v1 (framing record); if playback grows the deck card, the engineer may split it.
