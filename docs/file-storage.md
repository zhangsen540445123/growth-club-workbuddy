# File storage and avatar verification

## Storage model

V4 adds `gcw_file_blobs` and nullable `gcw_files.blob_id`. Every successful upload
still owns a separate file row, random access key and logical `shared/...` path.
New uploads with identical bytes share a single entity under `blobs/`. SHA-256
and actual byte length identify an entity; names, owners and visibility remain
on the individual upload rows. No extra image or video re-encoding is performed.

Uploads are streamed into `.staging` under `FILE_UPLOAD_PATH`. A database unique
constraint and transaction row lock serialize publication of identical content,
including across application instances using the same database and upload mount.
The existing entity is verified before reuse. Missing or corrupt entities are
repaired from the new upload. All instances must mount the same upload volume.

The file row is committed before a successful response is returned. Request
staging files are removed on success or failure. A process interruption or failed
database commit can leave an unreferenced entity. This release deliberately does
not delete such files. Direct physical deletion through `StorageService.delete`
is disabled: cleanup must account for all references before it can be introduced.

Legacy rows with a null `blob_id` continue reading their original physical path.
V4 does not move, hash, deduplicate or delete legacy files during migration.

## URLs and deployment

The upload response keeps `ok/id/path/key/url/kind/contentType/size`. `path` is a
logical reference, not the physical location of a shared entity. Applications
must use `url` for display and keep `path` for existing business APIs.

`FILE_PUBLIC_BASE_URL` accepts an origin, an origin ending in `/api`, or the
previous `/api/files` form. A blank value produces `/api/files/public/{key}`.
The recommended value is `https://your-domain.example.com/api`.

Back up the database and upload volume together before deployment. Deploy the
backend with V4, then release the mini program. V4 requires permission to create
the new table and add its foreign key. No manual SQL is needed with Flyway enabled.

Do not downgrade to the legacy backend reader after accepting V4 uploads: it
cannot resolve blob-backed logical paths. Recovery requires a compatible backend,
or stopping uploads and restoring a matching database and volume backup.

JSON backups now use schema version 2.2 and contain both file tables and member
feed preferences. Versions 2.1 and 2.2 require both file tables; entities are
restored before upload references. Version 2.2 also requires the preferences
table. Older supported backups retain existing file metadata and preferences
when those optional tables are absent. JSON exports
contain metadata only, not image/video bytes; copy the upload volume separately.

## Verification

`FileStorageIntegrationTest` uses a disposable local MySQL database. It refuses
non-loopback URLs and requires a database named `gcw_file_test`. Provide
`GCW_TEST_DB_URL=jdbc:mysql://127.0.0.1:<port>/gcw_file_test?useSSL=false&allowPublicKeyRetrieval=true`
with the isolated user `gcw_test` and test-only password `gcw_test_only`.
Without the variable, the integration class is skipped. Unit tests always run.

Coverage includes V3-to-V4 migration, real MyBatis Map aliases, old URLs,
concurrent duplicate uploads, independent ownership, file response content type,
missing/corrupt entities, database failure, disk failure and staging cleanup.

Mini program acceptance: select an avatar through WeChat or the album, save it,
reopen the profile sheet, switch tabs and sign in again. The avatar must remain
visible. Failed uploads restore the old preview. If saving succeeded but the
profile refresh failed, keep the saved avatar and report the refresh failure.
No page layout or style changes are part of this release.

The local read-only inventory utility is `D:\ai-temp\gcw-file-fix\audit-files.py`.
It supports exported file metadata plus a local upload root, or the existing
authorized test SSH configuration. Reports are constrained to `D:\ai-temp`.
It reports duplicate groups, estimated savings, missing references, integrity
mismatches, unregistered files and scan errors. It performs no database writes,
remote file writes or deletions. Active uploads can change the inventory; a fresh
scan is required before any future cleanup decision.
