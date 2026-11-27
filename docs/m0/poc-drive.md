# M0: Google Drive PoC (2026-11-27)

Script: `backend/spikes/drive-poc.sh` (curl + jq spike, not production code; the blueprint said Java CLI, but this was enough for the questions). The API key is read from `.env` and sent in a header.

**Result: GO** for this folder with a plain API key (no OAuth). Fallback remains ManualUpload.

| Check | Result |
|---|---|
| List public folder | 15 files, all PDF |
| Pagination (`pageSize=4`) | All 15 returned |
| Metadata | `md5Checksum`, `sha256Checksum`, `modifiedTime`, `size`, `capabilities.canDownload` present on all |
| Resource keys | None on these files |
| Download (`alt=media`) | 6 of 6 allowlisted files; our SHA-256 equals Drive's `sha256Checksum` |
| Unknown id | 404 `notFound` for both list and download |

**Not tested (no sample available or not provoked):** resource-key header, `cannotDownloadFile`, download quota and rate limits, shortcuts, nested folders, Google-native export, other operators' folders.

Note: every file has the same `modifiedTime` (2026-07-22T04:37:38Z), likely a bulk upload. `modifiedTime` alone can't order competing files from this folder (blueprint conflict precedence).
