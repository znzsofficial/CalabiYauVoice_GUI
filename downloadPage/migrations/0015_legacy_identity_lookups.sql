-- Only unresolved, claimable rows belong in the identity repair path.
CREATE INDEX idx_pending_comment_author ON profile_comments(author_wiki_user_id,author_bid)
  WHERE author_wiki_user_id IS NULL AND author_bid <> 'anon';
CREATE INDEX idx_pending_like_author ON profile_likes(author_bid)
  WHERE author_wiki_user_id IS NULL;
CREATE INDEX idx_pending_notification_recipient ON reply_notifications(recipient_wiki_user_id,recipient_bid, id DESC)
  WHERE recipient_wiki_user_id IS NULL;
