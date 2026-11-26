-- 课程学习笔记协同与智能摘要平台：初始库结构（对应设计文档 §4）
-- 所有表统一 utf8mb4；时间字段使用 DATETIME(3)

SET NAMES utf8mb4;

-- ========== 账号与权限 ==========
CREATE TABLE `user` (
  `id`            BIGINT       NOT NULL AUTO_INCREMENT,
  `email`         VARCHAR(128) NOT NULL,
  `password_hash` VARCHAR(255) NOT NULL,
  `nickname`      VARCHAR(64)  NOT NULL,
  `avatar_key`    VARCHAR(255) DEFAULT NULL,
  `role`          VARCHAR(16)  NOT NULL DEFAULT 'USER',
  `status`        TINYINT      NOT NULL DEFAULT 1,
  `created_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_email` (`email`),
  KEY `idx_user_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- ========== 课程组织 ==========
CREATE TABLE `course` (
  `id`                BIGINT       NOT NULL AUTO_INCREMENT,
  `owner_id`          BIGINT       NOT NULL,
  `name`              VARCHAR(128) NOT NULL,
  `description`       TEXT         DEFAULT NULL,
  `invite_code`       VARCHAR(32)  DEFAULT NULL,
  `invite_expire_at`  DATETIME(3)  DEFAULT NULL,
  `invite_max_uses`   INT          NOT NULL DEFAULT 0,
  `invite_used`       INT          NOT NULL DEFAULT 0,
  `join_mode`         VARCHAR(16)  NOT NULL DEFAULT 'CODE',
  `created_at`        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at`        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  `deleted`           TINYINT      NOT NULL DEFAULT 0,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_course_invite_code` (`invite_code`),
  KEY `idx_course_owner` (`owner_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `course_member` (
  `course_id` BIGINT      NOT NULL,
  `user_id`   BIGINT      NOT NULL,
  `role`      VARCHAR(16) NOT NULL DEFAULT 'VIEWER',
  `joined_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`course_id`, `user_id`),
  KEY `idx_member_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `chapter` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT,
  `course_id`  BIGINT       NOT NULL,
  `parent_id`  BIGINT       NOT NULL DEFAULT 0,
  `title`      VARCHAR(128) NOT NULL,
  `sort_path`  VARCHAR(255) NOT NULL DEFAULT '/',
  `created_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_chapter_course` (`course_id`, `sort_path`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `material` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT,
  `course_id`   BIGINT       NOT NULL,
  `uploader_id` BIGINT       NOT NULL,
  `name`        VARCHAR(255) NOT NULL,
  `bucket`      VARCHAR(64)  NOT NULL,
  `object_key`  VARCHAR(255) NOT NULL,
  `size`        BIGINT       NOT NULL DEFAULT 0,
  `mime`        VARCHAR(128) DEFAULT NULL,
  `checksum`    VARCHAR(64)  DEFAULT NULL,
  `created_at`  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_material_course` (`course_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- ========== 笔记 ==========
CREATE TABLE `note` (
  `id`           BIGINT       NOT NULL AUTO_INCREMENT,
  `course_id`    BIGINT       NOT NULL,
  `chapter_id`   BIGINT       NOT NULL DEFAULT 0,
  `author_id`    BIGINT       NOT NULL,
  `title`        VARCHAR(255) NOT NULL DEFAULT '',
  `content_text` MEDIUMTEXT   DEFAULT NULL,
  `visibility`   VARCHAR(16)  NOT NULL DEFAULT 'PRIVATE',
  `version`      INT          NOT NULL DEFAULT 0,
  `deleted_at`   DATETIME(3)  DEFAULT NULL,
  `created_at`   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at`   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_note_course_chapter` (`course_id`, `chapter_id`, `updated_at`),
  KEY `idx_note_course_visibility` (`course_id`, `visibility`),
  KEY `idx_note_author` (`author_id`, `updated_at`),
  FULLTEXT KEY `ft_note` (`title`, `content_text`) WITH PARSER ngram
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `note_permission` (
  `note_id`    BIGINT      NOT NULL,
  `user_id`    BIGINT      NOT NULL,
  `level`      VARCHAR(8)  NOT NULL DEFAULT 'READ',
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`note_id`, `user_id`),
  KEY `idx_note_perm_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `note_doc` (
  `note_id`    BIGINT      NOT NULL,
  `state`      MEDIUMBLOB  DEFAULT NULL,
  `state_hash` VARCHAR(64) DEFAULT NULL,
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`note_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `note_draft` (
  `note_id`    BIGINT      NOT NULL,
  `user_id`    BIGINT      NOT NULL,
  `content`    MEDIUMTEXT  DEFAULT NULL,
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`note_id`, `user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `note_version` (
  `id`              BIGINT       NOT NULL AUTO_INCREMENT,
  `note_id`         BIGINT       NOT NULL,
  `version_no`      INT          NOT NULL,
  `kind`            VARCHAR(16)  NOT NULL DEFAULT 'AUTO',
  `base_version_id` BIGINT       DEFAULT NULL,
  `patch`           MEDIUMTEXT   DEFAULT NULL,
  `content`         MEDIUMTEXT   DEFAULT NULL,
  `content_hash`    VARCHAR(64)  NOT NULL,
  `size`            INT          NOT NULL DEFAULT 0,
  `created_by`      BIGINT       DEFAULT NULL,
  `created_at`      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_note_version_no` (`note_id`, `version_no`),
  KEY `idx_version_note_time` (`note_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- ========== 标签 / 收藏 ==========
CREATE TABLE `tag` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT,
  `course_id`  BIGINT       NOT NULL,
  `name`       VARCHAR(64)  NOT NULL,
  `created_by` BIGINT       NOT NULL,
  `created_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_tag_course_name` (`course_id`, `name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `note_tag` (
  `note_id` BIGINT NOT NULL,
  `tag_id`  BIGINT NOT NULL,
  PRIMARY KEY (`note_id`, `tag_id`),
  KEY `idx_note_tag_tag` (`tag_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `favorite` (
  `user_id`    BIGINT      NOT NULL,
  `note_id`    BIGINT      NOT NULL,
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`user_id`, `note_id`),
  KEY `idx_favorite_note` (`note_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- ========== 评论 / 批注 ==========
CREATE TABLE `comment` (
  `id`           BIGINT       NOT NULL AUTO_INCREMENT,
  `note_id`      BIGINT       NOT NULL,
  `author_id`    BIGINT       NOT NULL,
  `parent_id`    BIGINT       NOT NULL DEFAULT 0,
  `content`      TEXT         NOT NULL,
  `anchor_start` INT          DEFAULT NULL,
  `anchor_end`   INT          DEFAULT NULL,
  `anchor_hash`  VARCHAR(64)  DEFAULT NULL,
  `anchor_text`  VARCHAR(255) DEFAULT NULL,
  `status`       VARCHAR(16)  NOT NULL DEFAULT 'OPEN',
  `deleted`      TINYINT      NOT NULL DEFAULT 0,
  `created_at`   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at`   DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_comment_note` (`note_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- ========== 通知 ==========
CREATE TABLE `notification` (
  `id`         BIGINT       NOT NULL AUTO_INCREMENT,
  `user_id`    BIGINT       NOT NULL,
  `type`       VARCHAR(32)  NOT NULL,
  `title`      VARCHAR(255) NOT NULL,
  `payload`    TEXT         DEFAULT NULL,
  `read_at`    DATETIME(3)  DEFAULT NULL,
  `created_at` DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_notification_user` (`user_id`, `read_at`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- ========== AI ==========
CREATE TABLE `ai_task` (
  `id`         BIGINT      NOT NULL AUTO_INCREMENT,
  `user_id`    BIGINT      NOT NULL,
  `note_id`    BIGINT      DEFAULT NULL,
  `course_id`  BIGINT      DEFAULT NULL,
  `type`       VARCHAR(32) NOT NULL,
  `params`     TEXT        DEFAULT NULL,
  `status`     VARCHAR(16) NOT NULL DEFAULT 'PENDING',
  `progress`   INT         NOT NULL DEFAULT 0,
  `result_ref` VARCHAR(64) DEFAULT NULL,
  `result`     MEDIUMTEXT  DEFAULT NULL,
  `error_code` VARCHAR(64) DEFAULT NULL,
  `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_ai_task_user` (`user_id`, `created_at`),
  KEY `idx_ai_task_status` (`status`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `ai_cache` (
  `cache_key`      VARCHAR(64) NOT NULL,
  `result`         MEDIUMTEXT  NOT NULL,
  `model`          VARCHAR(64) NOT NULL,
  `prompt_version` VARCHAR(32) NOT NULL,
  `expire_at`      DATETIME(3) NOT NULL,
  `created_at`     DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`cache_key`),
  KEY `idx_cache_expire` (`expire_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `ai_usage` (
  `id`                BIGINT       NOT NULL AUTO_INCREMENT,
  `user_id`           BIGINT       NOT NULL,
  `day`               DATE         NOT NULL,
  `model`             VARCHAR(64)  NOT NULL,
  `task_type`         VARCHAR(32)  NOT NULL,
  `prompt_tokens`     INT          NOT NULL DEFAULT 0,
  `completion_tokens` INT          NOT NULL DEFAULT 0,
  `cost`              DECIMAL(10,4) NOT NULL DEFAULT 0,
  `created_at`        DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_usage_user_day` (`user_id`, `day`, `model`, `task_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

-- ========== 统计 / 审计 / 配置 ==========
CREATE TABLE `stats_daily` (
  `id`           BIGINT      NOT NULL AUTO_INCREMENT,
  `scope`        VARCHAR(16) NOT NULL,
  `target_id`    BIGINT      NOT NULL,
  `day`          DATE        NOT NULL,
  `notes`        INT         NOT NULL DEFAULT 0,
  `words`        INT         NOT NULL DEFAULT 0,
  `active_users` INT         NOT NULL DEFAULT 0,
  `edits`        INT         NOT NULL DEFAULT 0,
  `created_at`   DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_stats_scope_target_day` (`scope`, `target_id`, `day`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `audit_log` (
  `id`          BIGINT       NOT NULL AUTO_INCREMENT,
  `operator_id` BIGINT       NOT NULL,
  `action`      VARCHAR(64)  NOT NULL,
  `target_type` VARCHAR(32)  NOT NULL,
  `target_id`   VARCHAR(64)  DEFAULT NULL,
  `before_data` TEXT         DEFAULT NULL,
  `after_data`  TEXT         DEFAULT NULL,
  `ip`          VARCHAR(64)  DEFAULT NULL,
  `trace_id`    VARCHAR(64)  DEFAULT NULL,
  `created_at`  DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_audit_time` (`created_at`),
  KEY `idx_audit_operator` (`operator_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

CREATE TABLE `app_setting` (
  `setting_key`   VARCHAR(64)  NOT NULL,
  `setting_value` VARCHAR(512) NOT NULL,
  `updated_at`    DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`setting_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;
