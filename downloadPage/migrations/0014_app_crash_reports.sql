-- One sample per version and stack. No device, account or source identifiers.
CREATE TABLE app_crash_reports (
  signature TEXT PRIMARY KEY NOT NULL,
  version_name TEXT NOT NULL,
  version_code INTEGER NOT NULL,
  android_api INTEGER NOT NULL,
  exception TEXT NOT NULL,
  frames TEXT NOT NULL,
  report_count INTEGER NOT NULL,
  first_seen INTEGER NOT NULL,
  last_seen INTEGER NOT NULL
) WITHOUT ROWID;
CREATE INDEX idx_app_crash_reports_last_seen ON app_crash_reports(last_seen, signature);

-- Short-lived idempotency receipts contain no sample or link to a sender.
CREATE TABLE app_crash_receipts (
  report_id_hash TEXT PRIMARY KEY NOT NULL,
  fingerprint TEXT NOT NULL,
  received_at INTEGER NOT NULL
) WITHOUT ROWID;
CREATE INDEX idx_app_crash_receipts_received_at ON app_crash_receipts(received_at, report_id_hash);
