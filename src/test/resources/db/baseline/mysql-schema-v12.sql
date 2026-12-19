-- 운영 DB 스키마 (Flyway V12 적용 상태, 2026-12-20). 데이터 없음.

-- 마이그레이션 테스트가 이 위에 다음 버전을 적용하고 엔티티와 맞는지 확인한다.

SET FOREIGN_KEY_CHECKS = 0;

CREATE TABLE `admins` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `admin_id` varchar(50) NOT NULL,
  `created_at` datetime(6) NOT NULL,
  `password` varchar(255) NOT NULL,
  `updated_at` datetime(6) NOT NULL,
  `user_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKrduos36liihdyhb3g7vpr5qnd` (`admin_id`),
  UNIQUE KEY `UKpiovo1hsx7hi5f9ax85epqya9` (`user_id`),
  CONSTRAINT `FKgc8dtql9mkq268detxiox7fpm` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `users` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `bookmark` bit(1) DEFAULT NULL,
  `calendar` bit(1) DEFAULT NULL,
  `marketing` bit(1) DEFAULT NULL,
  `push` bit(1) DEFAULT NULL,
  `auto_add_bookmark_to_calendar` bit(1) NOT NULL,
  `created_at` datetime(6) DEFAULT NULL,
  `device_token` varchar(255) DEFAULT NULL,
  `email` varchar(255) DEFAULT NULL,
  `nickname` varchar(255) DEFAULT NULL,
  `provider_id` varchar(255) DEFAULT NULL,
  `provider_type` tinyint DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_provider` (`provider_type`,`provider_id`),
  KEY `providerId` (`provider_id`),
  KEY `nickname` (`nickname`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `hosts` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `name` varchar(255) DEFAULT NULL,
  `thumbnail` varchar(255) DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK9g0hg6hkng2b8htbsnmjtpmg3` (`name`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `events` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) DEFAULT NULL,
  `end_at` datetime(6) DEFAULT NULL,
  `event_type` enum('CONFERENCE','CONTEST','CONTINUING_EDUCATION','EDUCATION','ETC','SEMINAR','WEBINAR','WORKSHOP','VOLUNTEER','TRAINING','SUPPORTERS') CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci DEFAULT NULL,
  `recruitment_end_at` datetime(6) DEFAULT NULL,
  `recruitment_start_at` datetime(6) DEFAULT NULL,
  `start_at` datetime(6) DEFAULT NULL,
  `thumbnail` varchar(255) DEFAULT NULL,
  `title` varchar(255) DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  `uri` text CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci,
  `status` enum('ACTIVE','EVENT_WAITING','FINISHED','PENDING','RECRUITING','RECRUITMENT_WAITING','SUPPORTERS') CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci NOT NULL,
  `status_group` enum('ACTIVE','FINISHED','PENDING') DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_status_id` (`status`,`id` DESC),
  KEY `idx_status_start_at_asc_id` (`status`,`start_at`,`id` DESC),
  KEY `idx_status_start_at_desc_id` (`status`,`start_at` DESC,`id` DESC),
  KEY `idx_status_recruitment_asc_id` (`status`,`recruitment_end_at`,`id` DESC),
  KEY `idx_status_recruitment_desc_id` (`status`,`recruitment_end_at` DESC,`id` DESC),
  KEY `idx_status_group_id` (`status_group`,`id` DESC),
  KEY `idx_status_group_start_at_asc_id` (`status_group`,`start_at`,`id` DESC),
  KEY `idx_status_group_start_at_desc_id` (`status_group`,`start_at` DESC,`id` DESC),
  KEY `idx_status_group_recruitment_asc_id` (`status_group`,`recruitment_end_at`,`id` DESC),
  KEY `idx_status_group_recruitment_desc_id` (`status_group`,`recruitment_end_at` DESC,`id` DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `event_hosts` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `event_id` bigint NOT NULL,
  `host_id` bigint NOT NULL,
  `sort_order` int NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_event_hosts_event_host` (`event_id`,`host_id`),
  KEY `idx_event_hosts_host_event` (`host_id`,`event_id`),
  CONSTRAINT `fk_event_host_event` FOREIGN KEY (`event_id`) REFERENCES `events` (`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_event_host_host` FOREIGN KEY (`host_id`) REFERENCES `hosts` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `views` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `count` int NOT NULL,
  `event_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKi590vqery9ru4c1v3nc3fmkn3` (`event_id`),
  KEY `idx_count_event` (`count` DESC,`event_id` DESC),
  CONSTRAINT `FKbmsllkmg09pxdbvhtvew25hu` FOREIGN KEY (`event_id`) REFERENCES `events` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `bookmarks` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) DEFAULT NULL,
  `is_added_to_calendar` bit(1) NOT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  `event_id` bigint DEFAULT NULL,
  `user_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKecf0w32us7r5esrx5o4xl5y3v` (`user_id`,`event_id`),
  KEY `FK5180rcunaogkv8wgj4egf55xd` (`event_id`),
  CONSTRAINT `FK5180rcunaogkv8wgj4egf55xd` FOREIGN KEY (`event_id`) REFERENCES `events` (`id`),
  CONSTRAINT `FKdbsho2e05w5r13fkjqfjmge5f` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `companies` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `busi_cont` text,
  `busi_size` varchar(255) DEFAULT NULL,
  `business_number` varchar(255) DEFAULT NULL,
  `capital_amt` bigint DEFAULT NULL,
  `corp_addr` text,
  `corp_nm` varchar(255) DEFAULT NULL,
  `created_at` datetime(6) NOT NULL,
  `home_pg` varchar(1000) DEFAULT NULL,
  `ind_tp_cd_nm` varchar(255) DEFAULT NULL,
  `reper_nm` varchar(255) DEFAULT NULL,
  `tot_psncnt` bigint DEFAULT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  `yr_sales_amt` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKrnj5dhq8dihsu7afygc2oxa79` (`business_number`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `company_bookmarks` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  `company_id` bigint DEFAULT NULL,
  `user_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_company_bookmark_user_company` (`user_id`,`company_id`),
  KEY `FK3enyo8boyxw0m6c9o9df4d9lp` (`company_id`),
  CONSTRAINT `FK3enyo8boyxw0m6c9o9df4d9lp` FOREIGN KEY (`company_id`) REFERENCES `companies` (`id`),
  CONSTRAINT `FKc2cpd8o3279kot6hxchnniqx7` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `job_postings` (
  `id` bigint NOT NULL AUTO_INCREMENT COMMENT '채용공고 ID',
  `attach_file_url` varchar(1000) DEFAULT NULL COMMENT '회사소개 첨부파일 URL',
  `certificate` text COMMENT '자격면허',
  `charger_fax_no` varchar(255) DEFAULT NULL COMMENT '팩스번호',
  `collect_psncnt` varchar(255) DEFAULT NULL COMMENT '모집인원',
  `comp_abl` text COMMENT '컴퓨터활용능력',
  `contact_telno` varchar(255) DEFAULT NULL COMMENT '전화번호',
  `created_at` datetime(6) NOT NULL COMMENT '생성 시각',
  `disable_cvntl` text COMMENT '장애인 편의시설',
  `dtl_recr_cont_url` varchar(1000) DEFAULT NULL COMMENT '상세모집내용 URL',
  `edu_nm` varchar(255) DEFAULT NULL COMMENT '학력',
  `emp_charger_dpt` text COMMENT '채용부서',
  `emp_tp_cd` varchar(255) DEFAULT NULL COMMENT '고용형태코드',
  `emp_tp_nm` varchar(255) DEFAULT NULL COMMENT '고용형태명',
  `enter_tp_cd` varchar(255) DEFAULT NULL COMMENT '경력조건코드',
  `enter_tp_nm` varchar(255) DEFAULT NULL COMMENT '경력조건명',
  `etc_hope_cont` text COMMENT '기타안내',
  `etc_pf_cond` text COMMENT '기타 우대조건',
  `etc_welfare` text COMMENT '기타복리후생',
  `exit_no_cd` varchar(255) DEFAULT NULL COMMENT '근무지 지하철역 출구번호',
  `for_lang` text COMMENT '외국어 요건',
  `four_ins` text COMMENT '연금 및 4대보험',
  `is_active` bit(1) NOT NULL COMMENT '서비스 노출용 활성 여부',
  `job_cont` text COMMENT '직무내용',
  `jobs_cd` varchar(255) DEFAULT NULL COMMENT '직종코드',
  `jobs_nm` varchar(255) DEFAULT NULL COMMENT '모집직종명',
  `line_cd` varchar(255) DEFAULT NULL COMMENT '근무지 지하철 호선코드',
  `major` text COMMENT '전공 요건',
  `max_edubg_icd` varchar(255) DEFAULT NULL COMMENT '최대학력코드',
  `min_edubg_icd` varchar(255) DEFAULT NULL COMMENT '최소학력코드',
  `mltsvc_exc_hope` text COMMENT '병역특례채용희망',
  `near_line` text COMMENT '인근 전철역',
  `pf_cond` text COMMENT '우대조건',
  `rcpt_mthd` text COMMENT '접수방법',
  `receipt_close_dt` varchar(255) DEFAULT NULL COMMENT '접수마감일 원문',
  `region_cd` varchar(255) DEFAULT NULL COMMENT '근무지역코드',
  `rel_jobs_nm` text COMMENT '관련직종명',
  `retirepay` text COMMENT '퇴직금',
  `sal_tp_cd` varchar(255) DEFAULT NULL COMMENT '임금형태코드',
  `sal_tp_nm` varchar(255) DEFAULT NULL COMMENT '임금조건명',
  `sel_mthd` text COMMENT '전형방법',
  `sta_area_region_cd` varchar(255) DEFAULT NULL COMMENT '근무지 지하철 지역코드',
  `sta_nm_cd` varchar(255) DEFAULT NULL COMMENT '근무지 지하철역코드',
  `submit_doc` text COMMENT '제출서류 준비물',
  `updated_at` datetime(6) DEFAULT NULL COMMENT '수정 시각',
  `walk_dist_cd` varchar(255) DEFAULT NULL COMMENT '근무지 지하철역 출구거리코드',
  `wanted_auth_no` varchar(255) NOT NULL COMMENT '고용24 구인인증번호',
  `wanted_title` text COMMENT '구인제목',
  `work_region` text COMMENT '근무예정지 원문',
  `workday_workhr_cont` text COMMENT '근무시간/형태',
  `company_id` bigint DEFAULT NULL COMMENT '연결된 기업 정보 ID',
  `posted_at` datetime(6) NOT NULL COMMENT '고용24 등록 시각',
  `expires_at` datetime(6) DEFAULT NULL COMMENT '정렬용 마감 시각',
  `salary_min` bigint DEFAULT NULL COMMENT '정렬용 환산 연간 최소 급여(원)',
  `source_type` varchar(30) NOT NULL DEFAULT 'WORK24' COMMENT '수집 출처',
  `duplicate_of_id` bigint DEFAULT NULL COMMENT '같은 공고로 판정된 고용24 공고 ID (목록 미노출)',
  `duplicate_hint_ids` varchar(500) DEFAULT NULL COMMENT '수집 출처가 같은 공고라고 알려 준 우선 출처 공고 ID (쉼표 구분)',
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKi8i3nfs76p3fo30h5xat0p091` (`wanted_auth_no`),
  KEY `FKsqi8bt5rigxvxpos31t4eonss` (`company_id`),
  KEY `idx_job_postings_active_created` (`is_active`,`posted_at` DESC,`id` DESC),
  KEY `idx_job_postings_active_expires` (`is_active`,`expires_at`,`id` DESC),
  KEY `idx_job_postings_active_salary` (`is_active`,`salary_min` DESC,`id` DESC),
  CONSTRAINT `FKsqi8bt5rigxvxpos31t4eonss` FOREIGN KEY (`company_id`) REFERENCES `companies` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='채용공고';

CREATE TABLE `job_bookmarks` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL,
  `updated_at` datetime(6) DEFAULT NULL,
  `job_posting_id` bigint DEFAULT NULL,
  `user_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_job_bookmark_user_job` (`user_id`,`job_posting_id`),
  KEY `FKbx8xy3d5h7971u5sxmsd1my4f` (`job_posting_id`),
  CONSTRAINT `FKbx8xy3d5h7971u5sxmsd1my4f` FOREIGN KEY (`job_posting_id`) REFERENCES `job_postings` (`id`),
  CONSTRAINT `FKiphs85abo1ckxnmmmeetc2b2y` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `job_posting_corp_attach_list` (
  `job_posting_id` bigint NOT NULL,
  `attach_file_url` varchar(1000) DEFAULT NULL,
  KEY `FKdpfdiyxsyu5p7wj1ljniju6ll` (`job_posting_id`),
  CONSTRAINT `FKdpfdiyxsyu5p7wj1ljniju6ll` FOREIGN KEY (`job_posting_id`) REFERENCES `job_postings` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='제출서류 양식 첨부파일 URL';

CREATE TABLE `job_posting_keyword_list` (
  `job_posting_id` bigint NOT NULL,
  `srch_keyword_nm` varchar(255) DEFAULT NULL,
  KEY `FKhtbhqjosue51uydf6mf5qh7ak` (`job_posting_id`),
  CONSTRAINT `FKhtbhqjosue51uydf6mf5qh7ak` FOREIGN KEY (`job_posting_id`) REFERENCES `job_postings` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='검색 키워드';

CREATE TABLE `job_sync_states` (
  `source_type` varchar(30) NOT NULL,
  `last_full_sync_at` datetime(6) DEFAULT NULL,
  `last_synced_at` datetime(6) NOT NULL,
  PRIMARY KEY (`source_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `subscriptions` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `type` varchar(30) NOT NULL,
  `keyword` varchar(50) DEFAULT NULL,
  `host_id` bigint DEFAULT NULL,
  `event_type` varchar(30) DEFAULT NULL,
  `company_id` bigint DEFAULT NULL,
  `created_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `fk_subscription_user` (`user_id`),
  KEY `fk_subscription_host` (`host_id`),
  KEY `fk_subscription_company` (`company_id`),
  CONSTRAINT `fk_subscription_company` FOREIGN KEY (`company_id`) REFERENCES `companies` (`id`),
  CONSTRAINT `fk_subscription_host` FOREIGN KEY (`host_id`) REFERENCES `hosts` (`id`),
  CONSTRAINT `fk_subscription_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `alarms` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) DEFAULT NULL,
  `type` varchar(50) NOT NULL,
  `event_id` bigint DEFAULT NULL,
  `user_id` bigint DEFAULT NULL,
  `is_read` bit(1) NOT NULL,
  `job_posting_id` bigint DEFAULT NULL,
  `subscription_label` varchar(100) DEFAULT NULL COMMENT '알림을 울린 구독 대상 이름',
  `push_pending` bit(1) NOT NULL DEFAULT b'0' COMMENT '조용한 시간이라 아침으로 미룬 푸시',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_event_type` (`user_id`,`event_id`,`type`),
  KEY `FKseytojqmv1w3yahccxv62dwwt` (`event_id`),
  KEY `fk_alarm_job_posting` (`job_posting_id`),
  KEY `idx_alarms_push_pending` (`push_pending`),
  CONSTRAINT `fk_alarm_job_posting` FOREIGN KEY (`job_posting_id`) REFERENCES `job_postings` (`id`),
  CONSTRAINT `FKilo4nfh1j7nsepgoq8qf3208a` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`),
  CONSTRAINT `FKseytojqmv1w3yahccxv62dwwt` FOREIGN KEY (`event_id`) REFERENCES `events` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `user_device_tokens` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL,
  `token` varchar(512) NOT NULL,
  `updated_at` datetime(6) NOT NULL,
  `user_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_user_device_tokens_token` (`token`),
  KEY `idx_user_device_tokens_user_id` (`user_id`),
  CONSTRAINT `FKevk16cemgy1bwx5s0d6oa8x41` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `banned_ips` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `created_at` datetime(6) NOT NULL,
  `failure_count` int NOT NULL,
  `ip_address` varchar(45) NOT NULL,
  `is_banned` bit(1) NOT NULL,
  `last_failure_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKnudfg4apu9brl3x1kvdcm8co5` (`ip_address`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `admin_login_challenges` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `admin_id` bigint NOT NULL,
  `token_hash` varchar(64) NOT NULL,
  `code_hash` varchar(64) NOT NULL,
  `ip_address` varchar(45) NOT NULL,
  `user_agent` varchar(500) DEFAULT NULL,
  `expires_at` datetime(6) NOT NULL,
  `failed_attempts` int NOT NULL,
  `verified_at` datetime(6) DEFAULT NULL,
  `created_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_admin_login_challenges_token_hash` (`token_hash`),
  KEY `idx_admin_login_challenges_admin_created` (`admin_id`,`created_at`),
  CONSTRAINT `fk_admin_login_challenges_admin` FOREIGN KEY (`admin_id`) REFERENCES `admins` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `admin_trusted_devices` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `admin_id` bigint NOT NULL,
  `token_hash` varchar(64) NOT NULL,
  `ip_address` varchar(45) NOT NULL,
  `user_agent` varchar(500) DEFAULT NULL,
  `expires_at` datetime(6) NOT NULL,
  `created_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_admin_trusted_devices_token_hash` (`token_hash`),
  KEY `idx_admin_trusted_devices_admin` (`admin_id`),
  CONSTRAINT `fk_admin_trusted_devices_admin` FOREIGN KEY (`admin_id`) REFERENCES `admins` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

SET FOREIGN_KEY_CHECKS = 1;
