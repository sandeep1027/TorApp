# IDM 20.0 torrent details — REA notes

Target: user-supplied `idm.internet.download.manager_20.0-30257_...apkm`
(APKMirror bundle, package `idm.internet.download.manager`, versionName 20.0,
versionCode 30257, minSdk 24, targetSdk 35).

This is a behavioral analysis, not a source port. No IDM code, resources, or
assets are copied into TorApp; the Android implementation is original Kotlin
Compose code using libtorrent4j.

## Artifact findings

- The APKM contains `base.apk` plus ABI/density splits.
- The torrent engine is **FrostWire jlibtorrent**:
  `lib/arm64-v8a/libjlibtorrent.so` (~13 MB), with
  `com.frostwire.jlibtorrent.*` classes in the DEX.
- IDM's own torrent model is under `com.aspsine.multithreaddownload`:
  `Torrent`, `TorrentFile`, `Tracker`, `Peer`.
- `AndroidManifest.xml` registers `idm.internet.download.manager.TorrentDetails`
  and VIEW filters for `magnet:` and `application/x-bittorrent` / `.torrent`.
- The UI uses a toolbar + `TabLayout` + `ViewPager`. The torrent layouts are
  `activity_torrent_details`, `tab_torrent_details`, `tab_torrent_status`,
  `tab_torrent_files`, `tab_torrent_trackers`, `tab_torrent_peers`,
  `dialog_tracker`, and `torrent_file_selection_dialog`.
- `TorrentDetails` refreshes its fragments from a one-second `Timer` while
  resumed and receives download-state broadcasts from `DownloadService`.

## Model behavior

`Torrent` is a Parcelable snapshot with:

- identity: `hash`, `torrentFile` (saved metadata path), `resumeFile`, `comment`
- transfer: down/up speed, uploaded bytes, ETA, connected/total leechers and
  seeders, share ratio, active/seeding time, availability, checking progress
- pieces: `totalPieces`, `pieceSize`, `downloadedPieces`, metadata flag
- files: `TorrentFile[]`
- trackers: `Tracker[]` and an optional `newTrackers: String[]` override
- peers: `Peer[]`

`TorrentFile` holds `index`, `name`, `fullpath`, `size`, `downloaded`,
`Priority`, `selected`, and a directory flag. Priorities are exposed as
Normal/Medium/High (and Ignore), mapped to libtorrent priority values.

`Tracker` holds `announceUrl`, a numeric state, a message, and a `nonTracker`
flag. The state is derived from the tracker endpoint: working, updating,
not contacted, or not working. DHT, LSD and PEX are shown as pseudo-trackers
with a `nonTracker` flag.

`Peer` holds `ip:port`, client, progress, down/up payload speed, total
download/upload, and a seed flag.

## Tracker editing flow

The tracker tab shows DHT/LSD/PEX plus the announce URLs. "Edit trackers"
opens `dialog_tracker.xml`: a multi-line text box with **one URL per line**.
On OK, IDM:

1. splits the text on newlines, tabs and whitespace;
2. trims/filters empty and duplicate entries;
3. stores the list on `Torrent.newTrackers` (or clears it);
4. sends the list to `DownloadService` via the `torrent_trackers` extra;
5. applies the list to the live handle and requests an announce.

The same tab exposes "Reannounce" and the details menu exposes "Force recheck".
The tracker list is persisted with the download info, so editing survives a
restart.

## Files flow

The Files tab supports:

- select all / select none / reset / apply;
- a folder-aware view with per-file size, downloaded bytes and progress;
- Normal / Medium / High priority and Ignore (skip);
- applying the complete priority array to the torrent engine.

The selected set and priorities are persisted on the download record.

## TorApp mapping

| IDM | TorApp (libtorrent4j) |
| --- | --- |
| `Torrent.getTrackers()` | `TorrentHandle.trackers(): List<AnnounceEntry>` |
| edit tracker list | `TorrentHandle.replaceTrackers(list)` + `forceReannounce()` |
| reannounce | `TorrentHandle.forceReannounce()` |
| force recheck | `TorrentHandle.forceRecheck()` |
| `TorrentFile[]` | `TorrentInfo.files()` + `TorrentHandle.fileProgress()` |
| file priorities | `TorrentHandle.filePriorities()` / `prioritizeFiles(Priority[])` |
| `Peer[]` | `TorrentHandle.peerInfo(): List<PeerInfo>` |
| status fields | `TorrentStatus` (`totalDone`, payload rates, seed/peer counts, pieces, distributed copies) |
| tracker state | `AnnounceEntry.isVerified()` + `AnnounceInfohash.fails()/updating()/message()` |

TorApp's details route (`torrent/{id}`) polls the repository every second and
renders four tabs: Status, Files, Trackers, Peers. Tracker edits and file
priorities are applied to the live handle and stored in `DownloadRecord`
(`trackers`, `filePriorities`) for restore.

## Deliberate differences / limitations

- TorApp uses libtorrent4j, not FrostWire jlibtorrent; the native bindings are
  different but expose the same libtorrent concepts.
- IDM's speed-limit dialog, move-storage flow, save-`.torrent` flow, and
  tracker HTTP scrape details are not ported.
- Torrent comment and creation date are not exposed by libtorrent4j's
  `TorrentInfo` in the same way as jlibtorrent; TorApp omits those fields.
- DHT/LSD/PEX are shown as informational rows only; TorApp does not expose
  per-session discovery toggles yet.
- IDM gates its peer list behind a torrent setting; TorApp shows peers directly
  when libtorrent returns them.
