# Product

## Vision
People keep thousands of photos they do not want because cleaning a gallery is tedious. Keep or Toss makes it one swipe per photo, album by album, and never removes anything the user has not reviewed.

The owner's brief: "a Bumble like gallery image cleaner, where I can go album by album and clean up unwanted images from my gallery."

Success: photos reviewed per session, share of marked photos actually removed, space actually freed.

## Scope
In (v1): photo and video access, albums with counts, sizes and progress, a swipe deck with keep, toss, undo and resume, a review grid, move to trash or delete permanently, theme and haptics settings, help and about.

Out (v1): ads, duplicate or blur detection, cloud, accounts, SD-card-specific handling.

## Requirements
| ID | Requirement | Access and denial |
|---|---|---|
| G1 | Explain why photo access is needed before asking | None. Declined: the app says what is missing and offers to ask again |
| G2 | List albums with cover, item count, size and progress | `READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `READ_MEDIA_VISUAL_USER_SELECTED` (Android 14+). With selected-photos access, say that only the selection is shown |
| G3 | Swipe left to toss, right to keep, with buttons for both and an undo | As G2 |
| G4 | Keep each album's progress so a session can resume | None |
| G5 | Nothing is removed until the user reviews the marked items and confirms | System confirmation from `createTrashRequest` or `createDeleteRequest`. Cancel leaves everything |
| G6 | Report what really happened: items moved to trash, or space freed by permanent delete | None |
| G7 | No network access in v1 | No `INTERNET` permission |

## Research
`docs/research/2026-12-14-framing.md`: market, Google Play photo access policy, Android trash APIs, and what each role said.
