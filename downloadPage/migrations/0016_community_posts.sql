-- Existing roots retain their IDs and appear in general without rewriting their content.
ALTER TABLE profile_comments ADD COLUMN topic TEXT NOT NULL DEFAULT 'general'
  CHECK (topic IN ('general','guides','team','feedback'));
ALTER TABLE profile_comments ADD COLUMN title TEXT;
CREATE INDEX idx_public_topic_cursor ON profile_comments(target_bid,topic,created_at DESC,id DESC)
  WHERE root_id IS NULL AND hidden_at IS NULL;

CREATE TABLE comment_interactions (
  id INTEGER PRIMARY KEY AUTOINCREMENT,
  comment_id INTEGER NOT NULL REFERENCES profile_comments(id) ON DELETE CASCADE,
  kind TEXT NOT NULL CHECK (kind IN ('like','bookmark')),
  wiki_user_id INTEGER NOT NULL,
  UNIQUE(comment_id,kind,wiki_user_id)
);
CREATE INDEX idx_my_bookmarks ON comment_interactions(wiki_user_id,id DESC) WHERE kind='bookmark';
