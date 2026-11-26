-- 默认系统参数（管理后台可修改）
INSERT INTO `app_setting` (`setting_key`, `setting_value`) VALUES
  ('upload.image.max_mb', '10'),
  ('upload.attachment.max_mb', '50'),
  ('ai.daily.summary', '50'),
  ('ai.daily.qa', '100'),
  ('ai.cache.ttl_days', '7'),
  ('collab.snapshot.idle_seconds', '30'),
  ('collab.snapshot.update_threshold', '500'),
  ('collab.room.max_participants', '20')
ON DUPLICATE KEY UPDATE `setting_value` = VALUES(`setting_value`);
