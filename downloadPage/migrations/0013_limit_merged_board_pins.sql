-- Restore the per-board pin limit after legacy boards were merged.
WITH ranked_pins AS (
  SELECT id, ROW_NUMBER() OVER (
    PARTITION BY target_bid ORDER BY pinned_at DESC, id DESC
  ) AS pin_rank
  FROM profile_comments
  WHERE root_id IS NULL AND pinned_at IS NOT NULL AND hidden_at IS NULL AND deleted_at IS NULL
)
UPDATE profile_comments SET pinned_at=NULL
WHERE id IN (SELECT id FROM ranked_pins WHERE pin_rank>3);
