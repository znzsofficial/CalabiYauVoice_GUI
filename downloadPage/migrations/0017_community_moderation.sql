CREATE TABLE community_reports (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  comment_id INTEGER NOT NULL REFERENCES profile_comments(id) ON DELETE CASCADE,
  reporter INTEGER NOT NULL,
  reason TEXT NOT NULL CHECK(reason IN ('spam','abuse','other')),
  created_at INTEGER NOT NULL DEFAULT (unixepoch()),
  UNIQUE(comment_id,reporter)
);
CREATE TABLE community_preferences (
  owner INTEGER NOT NULL,
  kind TEXT NOT NULL CHECK(kind IN ('block','mute')),
  target INTEGER NOT NULL,
  PRIMARY KEY(owner,kind,target)
) WITHOUT ROWID;
